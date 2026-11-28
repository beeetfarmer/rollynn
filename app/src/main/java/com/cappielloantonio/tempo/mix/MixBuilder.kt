package com.cappielloantonio.tempo.mix

import androidx.annotation.Keep
import com.cappielloantonio.tempo.subsonic.models.Child

/** What a mix is built around, which decides its card's name and description. */
enum class MixKind { DAILY, REDISCOVER, DEEP_CUTS }

/** A finished mix: [number] counts daily mixes from 1; [leads] are the artists to name on its card. */
@Keep
data class BuiltMix(val kind: MixKind, val number: Int, val artist: String?, val leads: List<String>, val songs: List<Child>)

/** Where the builder gets its data; blocking calls, made off the main thread. Empty or null when unavailable. */
interface MixSource {
    /** Plays from the last [MixPlanner.WINDOW_DAYS] days, from this phone and the server. */
    fun recentPlays(now: Long): List<Play>

    /** Your most played artists of all time, with last-played dates where the server knows them. */
    fun lifetimeArtists(): List<LifetimeArtist>

    fun likedSongs(): List<Child>

    /** The artist's popular songs (needs the server's Last.fm data, so often empty). */
    fun topSongs(artistName: String, count: Int): List<Child>

    /** Songs from up to [albums] of the artist's albums. */
    fun artistSongs(artistId: String, albums: Int): List<Child>

    /** True when similar artists should come from AudioMuse-AI (the app's setting, and it's set up). */
    fun useAudioMuse(): Boolean

    /** Sonically similar artists from AudioMuse-AI as (id, name); null when it couldn't be asked. */
    fun audioMuseSimilarArtists(artistId: String, count: Int): List<Pair<String, String>>?

    /** The music server's songs by artists similar to this one. */
    fun serverSimilarSongs(artistId: String, count: Int): List<Child>

    fun genreSongs(genre: String, count: Int): List<Child>

    fun randomSongs(count: Int): List<Child>
}

/**
 * Builds the day's Made for you mixes: up to [DAILY_MIXES] daily mixes around the artists you're
 * playing lately, one Rediscover around an old favourite you've stopped playing, and Deep Cuts
 * of songs you've never played by artists you love. Similar artists follow the app's similar
 * artists setting (AudioMuse-AI or the server), falling back to the server, then to the genre.
 */
class MixBuilder(private val source: MixSource) {
    fun build(now: Long): List<BuiltMix> {
        val day = MixPlanner.dayOf(now)
        val plays = source.recentPlays(now)
        val recent = MixPlanner.scoreArtists(plays, now)
        val lifetime = source.lifetimeArtists()
        // With nothing played lately, fall back to all-time favourites so there are still mixes.
        val ranked = recent.ifEmpty { lifetime.map { SeedArtist(it.id, it.name, null, it.playCount.toDouble()) } }
        val yesterday = MixPlanner.pickSeeds(ranked, DAILY_MIXES, day - 1, emptySet()).map { it.id }.toSet()
        val seeds = MixPlanner.pickSeeds(ranked, DAILY_MIXES, day, yesterday)
        val since = now - MixPlanner.SKIP_PLAYED_DAYS * MixPlanner.DAY_MS
        val exclude = plays.filter { it.playedAt >= since }.map { it.songId }.toSet()
        val liked = lazy { source.likedSongs() }
        val used = HashSet<String>()
        val mixes = ArrayList<BuiltMix>()

        seeds.forEachIndexed { i, seed ->
            val songs = mixAround(seed.id, seed.name, seed.genre, liked, exclude, used, day, i)
            if (songs.size >= MIN_SONGS) {
                used += songs.map { it.id }
                mixes += BuiltMix(MixKind.DAILY, mixes.size + 1, seed.name, MixPlanner.leadArtists(songs, seed.name), songs)
            }
        }

        MixPlanner.rediscover(lifetime, ranked.map { it.id }.toSet() + recent.map { it.id }, now, 1, day).firstOrNull()?.let { old ->
            val songs = mixAround(old.id, old.name, null, liked, exclude, used, day, 10)
            if (songs.size >= MIN_SONGS) {
                used += songs.map { it.id }
                mixes += BuiltMix(MixKind.REDISCOVER, 0, old.name, MixPlanner.leadArtists(songs, old.name), songs)
            }
        }

        val favourites = (ranked.map { it.id to it.name } + lifetime.map { it.id to it.name }).distinctBy { it.first }.take(DEEP_CUT_ARTISTS)
        val catalogue = favourites.flatMap { source.artistSongs(it.first, DEEP_CUT_ALBUMS) }
        val deep = MixPlanner.deepCuts(catalogue, used, day)
        if (deep.size >= MIN_SONGS) mixes += BuiltMix(MixKind.DEEP_CUTS, 0, null, MixPlanner.leadArtists(deep, null), deep)
        return mixes
    }

    private fun mixAround(id: String, name: String, genre: String?, liked: Lazy<List<Child>>, exclude: Set<String>, used: Set<String>, day: Long, salt: Int): List<Child> {
        val own = ownSongs(id, name, MixPlanner.SEED_SONGS * 2)
        val similar = similarSongs(id)
        val near = similar.mapNotNull { it.artistId }.toSet() + id
        val likedHere = liked.value.filter { it.artistId in near }
        val fill = if (own.size + similar.size >= MixPlanner.MIX_SIZE * 2) emptyList() else {
            val g = genre ?: (own + similar).mapNotNull { it.genre?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            g?.let { source.genreSongs(it, FILL) }.orEmpty().ifEmpty { if (similar.isEmpty()) source.randomSongs(FILL) else emptyList() }
        }
        return MixPlanner.assemble(own, likedHere, similar, fill, exclude, used, day, salt)
    }

    private fun ownSongs(id: String, name: String, count: Int): List<Child> =
        source.topSongs(name, count).ifEmpty { source.artistSongs(id, 3) }

    private fun similarSongs(id: String): List<Child> {
        if (source.useAudioMuse()) {
            val artists = source.audioMuseSimilarArtists(id, SIMILAR_ARTISTS)
            val songs = artists.orEmpty().filter { it.first != id }.flatMap { (otherId, otherName) -> ownSongs(otherId, otherName, PER_SIMILAR) }
            if (songs.isNotEmpty()) return songs
        }
        return source.serverSimilarSongs(id, SERVER_SIMILAR)
    }

    companion object {
        const val DAILY_MIXES = 3
        const val MIN_SONGS = 10
        const val SIMILAR_ARTISTS = 8
        const val PER_SIMILAR = 8
        const val SERVER_SIMILAR = 80
        const val FILL = 60
        const val DEEP_CUT_ARTISTS = 4
        const val DEEP_CUT_ALBUMS = 4
    }
}
