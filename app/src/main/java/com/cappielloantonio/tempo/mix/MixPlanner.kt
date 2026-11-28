package com.cappielloantonio.tempo.mix

import com.cappielloantonio.tempo.subsonic.models.Child
import kotlin.math.pow
import kotlin.random.Random

/** One play of a song by [artistId], from the phone's play log or the server's recent plays. */
data class Play(val songId: String, val artistId: String, val artistName: String?, val genre: String?, val playedAt: Long)

/** An artist ranked by how much they've been played lately. */
data class SeedArtist(val id: String, val name: String, val genre: String?, val score: Double)

/** An artist with their all-time play count and when they were last played (null: unknown). */
data class LifetimeArtist(val id: String, val name: String, val playCount: Long, val lastPlayed: Long?)

/**
 * The decisions behind Made for you, kept free of the network so they can be tested: which
 * artists to build mixes around today, and which songs go in each. Everything random is seeded
 * by the day, so a mix stays the same all day and changes tomorrow.
 */
object MixPlanner {
    const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Plays older than this don't count towards what you're into now. */
    const val WINDOW_DAYS = 30

    /** A play this many days old counts half as much as one today. */
    const val HALF_LIFE_DAYS = 10.0

    /** Rediscover: artists unplayed for at least this long. */
    const val REDISCOVER_AFTER_DAYS = 45

    /** Songs played this recently are left out of the mixes. */
    const val SKIP_PLAYED_DAYS = 3

    const val MIX_SIZE = 50
    const val SEED_SONGS = 10
    const val LIKED_SONGS = 10
    const val PER_ARTIST = 5

    /** Seeds are drawn from this many of the top artists. */
    const val SEED_POOL = 8

    private const val YESTERDAY_WEIGHT = 0.35
    private const val SAME_GENRE_WEIGHT = 0.3

    /**
     * Artists by recent listening: each play in the last [WINDOW_DAYS] counts, newer ones more
     * (halving every [HALF_LIFE_DAYS]). Name is the latest seen; genre the most common.
     */
    fun scoreArtists(plays: List<Play>, now: Long): List<SeedArtist> {
        val from = now - WINDOW_DAYS * DAY_MS
        return plays.filter { it.playedAt in from..now && it.artistId.isNotBlank() }
            .groupBy { it.artistId }
            .map { (id, list) ->
                val score = list.sumOf { 0.5.pow((now - it.playedAt).toDouble() / DAY_MS / HALF_LIFE_DAYS) }
                val name = list.sortedByDescending { it.playedAt }.firstNotNullOfOrNull { it.artistName?.takeIf(String::isNotBlank) }
                val genre = list.mapNotNull { it.genre?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                SeedArtist(id, name.orEmpty(), genre, score)
            }
            .filter { it.name.isNotEmpty() }
            .sortedWith(compareByDescending<SeedArtist> { it.score }.thenBy { it.name.lowercase() })
    }

    /**
     * Today's [count] seeds, drawn from the top [SEED_POOL] by score. Yesterday's seeds ([avoid])
     * and genres already picked are less likely, so the deck rotates and the mixes differ.
     */
    fun pickSeeds(ranked: List<SeedArtist>, count: Int, day: Long, avoid: Set<String>): List<SeedArtist> {
        val random = Random(day)
        val pool = ranked.take(SEED_POOL).toMutableList()
        val picked = mutableListOf<SeedArtist>()
        while (picked.size < count && pool.isNotEmpty()) {
            val genres = picked.mapNotNull { it.genre?.lowercase() }.toSet()
            val weights = pool.map { a ->
                a.score.coerceAtLeast(1e-6) *
                    (if (a.id in avoid) YESTERDAY_WEIGHT else 1.0) *
                    (if (a.genre != null && a.genre.lowercase() in genres) SAME_GENRE_WEIGHT else 1.0)
            }
            val chosen = pool[weightedIndex(weights, random)]
            picked += chosen
            pool.remove(chosen)
        }
        return picked
    }

    /**
     * Up to [count] artists to rediscover: among your most played of all time, those not played
     * for [REDISCOVER_AFTER_DAYS] (by the server's last-played date and [recentIds], the artists
     * in your recent plays). Busier ones are likelier; the pick changes daily.
     */
    fun rediscover(lifetime: List<LifetimeArtist>, recentIds: Set<String>, now: Long, count: Int, day: Long): List<LifetimeArtist> {
        val before = now - REDISCOVER_AFTER_DAYS * DAY_MS
        val pool = lifetime.filter { it.playCount > 0 && it.id !in recentIds && (it.lastPlayed == null || it.lastPlayed < before) }
            .sortedByDescending { it.playCount }.take(15).toMutableList()
        val random = Random(day * 7 + 1)
        val picked = mutableListOf<LifetimeArtist>()
        while (picked.size < count && pool.isNotEmpty()) {
            val chosen = pool[weightedIndex(pool.map { it.playCount.toDouble() }, random)]
            picked += chosen
            pool.remove(chosen)
        }
        return picked
    }

    /**
     * A mix of up to [size] songs: the seed artist's own (at most [SEED_SONGS]), liked songs from
     * the seed and similar artists (at most [LIKED_SONGS]), then similar artists' songs, then
     * [fill] if still short. No artist but the seed gets more than [perArtist]; songs in
     * [exclude] (played lately) or [used] (in another mix) are skipped. The result is spread so
     * the same artist rarely plays twice in a row.
     */
    fun assemble(
        seedSongs: List<Child>,
        likedSongs: List<Child>,
        similarSongs: List<Child>,
        fill: List<Child>,
        exclude: Set<String>,
        used: Set<String>,
        day: Long,
        salt: Int,
        size: Int = MIX_SIZE,
        seedCap: Int = SEED_SONGS,
        perArtist: Int = PER_ARTIST,
    ): List<Child> {
        val random = Random(day * 31 + salt)
        val chosen = LinkedHashMap<String, Child>()
        val perArtistCount = HashMap<String, Int>()
        val seedKeys = seedSongs.map(::artistKey).toSet()

        fun take(songs: List<Child>, limit: Int, cap: Int) {
            var added = 0
            for (song in songs.shuffled(random)) {
                if (chosen.size >= size || added >= limit) return
                val id = song.id
                if (id.isBlank() || id in chosen || id in exclude || id in used) continue
                val key = artistKey(song)
                val artistCap = if (key in seedKeys) seedCap else cap
                if ((perArtistCount[key] ?: 0) >= artistCap) continue
                chosen[id] = song
                perArtistCount[key] = (perArtistCount[key] ?: 0) + 1
                added++
            }
        }

        take(seedSongs, seedCap, perArtist)
        take(likedSongs, LIKED_SONGS, perArtist)
        take(similarSongs, size, perArtist)
        take(fill, size, perArtist)
        return spread(chosen.values.shuffled(random))
    }

    /**
     * Up to [size] songs you've never played from [songs] (your favourite artists' catalogues),
     * at most [perArtist] each, skipping [used].
     */
    fun deepCuts(songs: List<Child>, used: Set<String>, day: Long, size: Int = 40, perArtist: Int = 10): List<Child> {
        val unplayed = songs.filter { (it.playCount ?: 0L) == 0L }
        return assemble(emptyList(), emptyList(), unplayed, emptyList(), emptySet(), used, day, salt = 97, size = size, perArtist = perArtist)
    }

    /** Reorders [songs] so the same artist rarely plays back to back. */
    fun spread(songs: List<Child>): List<Child> {
        val left = songs.toMutableList()
        val out = ArrayList<Child>(songs.size)
        // Always take from the artist with the most songs left (other than the one just played),
        // so a busy artist isn't left bunched up at the end.
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.let(::artistKey)
            val counts = left.groupingBy(::artistKey).eachCount()
            val pick = counts.filterKeys { it != last }.maxByOrNull { it.value }?.key ?: last
            out += left.removeAt(left.indexOfFirst { artistKey(it) == pick })
        }
        return out
    }

    /** The artists most present in [songs], most first: for a mix's "A, B, C and more". */
    fun leadArtists(songs: List<Child>, first: String?, count: Int = 3): List<String> {
        val names = songs.mapNotNull { it.artist?.takeIf(String::isNotBlank) }
        val ranked = names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        return (listOfNotNull(first?.takeIf { it in names || names.isEmpty() }) + ranked).distinct().take(count)
    }

    fun artistKey(song: Child): String = song.artistId?.takeIf(String::isNotBlank) ?: song.artist?.lowercase().orEmpty()

    /** The local day number for [now], so mixes turn over at midnight. */
    fun dayOf(now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        Math.floorDiv(now + zone.getOffset(now), DAY_MS)

    private fun weightedIndex(weights: List<Double>, random: Random): Int {
        val total = weights.sum()
        if (total <= 0) return random.nextInt(weights.size)
        var r = random.nextDouble() * total
        weights.forEachIndexed { i, w ->
            r -= w
            if (r <= 0) return i
        }
        return weights.lastIndex
    }
}
