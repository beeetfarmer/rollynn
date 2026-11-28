package com.cappielloantonio.tempo.mix

import com.cappielloantonio.tempo.mix.MixPlanner.DAY_MS
import com.cappielloantonio.tempo.subsonic.models.Child
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** Choosing Made for you's artists and songs: recent listening, daily rotation, caps and spreading. */
class MixPlannerTest {
    private val now = 1_800_000_000_000L
    private val day = MixPlanner.dayOf(now)

    private fun play(artist: String, daysAgo: Double, genre: String? = null, song: String = "$artist-${daysAgo}") =
        Play(song, artist, "Name $artist", genre, now - (daysAgo * DAY_MS).toLong())

    private fun song(id: String, artist: String, plays: Long? = null) =
        Child(id).apply { artistId = artist; this.artist = "Name $artist"; playCount = plays }

    private fun songs(artist: String, n: Int, prefix: String = artist) = (1..n).map { song("$prefix-$it", artist) }

    private fun seed(id: String, score: Double, genre: String? = null) = SeedArtist(id, "Name $id", genre, score)

    // Scoring recent listening

    @Test
    fun aFewPlaysThisWeekBeatManyLastMonth() {
        val plays = List(3) { play("new", 1.0 + it) } + List(6) { play("old", 25.0 + it % 4) }
        assertEquals(listOf("new", "old"), MixPlanner.scoreArtists(plays, now).map { it.id })
    }

    @Test
    fun aPlayHalvesInWeightEveryTenDays() {
        val score = MixPlanner.scoreArtists(listOf(play("a", 0.0), play("b", MixPlanner.HALF_LIFE_DAYS)), now).associate { it.id to it.score }
        assertEquals(1.0, score.getValue("a"), 1e-9)
        assertEquals(0.5, score.getValue("b"), 1e-9)
    }

    @Test
    fun playsOlderThanThirtyDaysOrInTheFutureDontCount() {
        val plays = listOf(play("old", MixPlanner.WINDOW_DAYS + 1.0), play("future", -1.0), play("now", 0.5))
        assertEquals(listOf("now"), MixPlanner.scoreArtists(plays, now).map { it.id })
    }

    @Test
    fun scoringTakesTheLatestNameAndTheCommonestGenreAndDropsNameless() {
        val plays = listOf(
            Play("1", "a", "Old Name", "Rock", now - 3 * DAY_MS),
            Play("2", "a", "New Name", "Jazz", now - DAY_MS),
            Play("3", "a", null, "Rock", now),
            Play("4", "x", " ", null, now),
            Play("5", "", "Blank Id", null, now),
        )
        val ranked = MixPlanner.scoreArtists(plays, now)
        assertEquals(listOf(SeedArtist("a", "New Name", "Rock", ranked[0].score)), ranked)
    }

    @Test
    fun equalScoresAreAToZ() {
        val plays = listOf(Play("1", "b", "Beta", null, now), Play("2", "a", "Alpha", null, now))
        assertEquals(listOf("Alpha", "Beta"), MixPlanner.scoreArtists(plays, now).map { it.name })
    }

    // Picking today's seeds

    @Test
    fun seedsAreTheSameAllDayAndChangeAcrossDays() {
        val ranked = (1..8).map { seed("a$it", 10.0 - it) }
        val today = MixPlanner.pickSeeds(ranked, 3, day, emptySet())
        assertEquals(today, MixPlanner.pickSeeds(ranked, 3, day, emptySet()))
        assertEquals(3, today.map { it.id }.distinct().size)
        val week = (0L until 7).map { MixPlanner.pickSeeds(ranked, 3, day + it, emptySet()).map { s -> s.id }.toSet() }
        assertTrue("the deck rotates over a week", week.distinct().size > 1)
    }

    @Test
    fun seedsComeOnlyFromTheTopEight() {
        val ranked = (1..20).map { seed("a$it", 100.0 - it) }
        val seen = (0L until 200).flatMap { MixPlanner.pickSeeds(ranked, 3, it, emptySet()) }.map { it.id }.toSet()
        assertEquals((1..8).map { "a$it" }.toSet(), seen)
    }

    @Test
    fun busierArtistsAreLikelierSeeds() {
        val ranked = listOf(seed("busy", 50.0), seed("quiet", 1.0), seed("other", 1.0), seed("rare", 1.0))
        val firsts = (0L until 400).map { MixPlanner.pickSeeds(ranked, 1, it, emptySet())[0].id }
        assertTrue(firsts.count { it == "busy" } > 300)
    }

    @Test
    fun yesterdaysSeedsAreLessLikely() {
        val ranked = (1..6).map { seed("a$it", 1.0) }
        val avoid = setOf("a1", "a2", "a3")
        val picks = (0L until 400).flatMap { MixPlanner.pickSeeds(ranked, 3, it, avoid) }.map { it.id }
        assertTrue(picks.count { it in avoid } < picks.count { it !in avoid } / 2)
    }

    @Test
    fun aSecondSeedPrefersAnotherGenre() {
        val ranked = listOf(seed("rock1", 1.0, "Rock"), seed("rock2", 1.0, "rock"), seed("jazz", 1.0, "Jazz"))
        val pairs = (0L until 400).map { MixPlanner.pickSeeds(ranked, 2, it, emptySet()).map { s -> s.id }.toSet() }
        val bothRock = pairs.count { it == setOf("rock1", "rock2") }
        assertTrue("two rock seeds should be the rarest pair, was $bothRock of 400", bothRock < 400 / 5)
    }

    @Test
    fun fewerArtistsThanMixesGivesFewerSeeds() {
        assertEquals(1, MixPlanner.pickSeeds(listOf(seed("only", 1.0)), 3, day, emptySet()).size)
        assertTrue(MixPlanner.pickSeeds(emptyList(), 3, day, emptySet()).isEmpty())
        assertEquals(2, MixPlanner.pickSeeds(listOf(seed("a", 0.0), seed("b", 0.0)), 3, day, emptySet()).size)
    }

    // Rediscover

    @Test
    fun rediscoverPicksOldFavouritesNotPlayedLately() {
        val lifetime = listOf(
            LifetimeArtist("recent", "Recent", 900, now - 2 * DAY_MS),
            LifetimeArtist("logged", "Logged", 800, null),
            LifetimeArtist("old", "Old", 600, now - 100 * DAY_MS),
            LifetimeArtist("never", "Never", 0, null),
        )
        assertEquals(listOf("old"), MixPlanner.rediscover(lifetime, setOf("logged"), now, 3, day).map { it.id })
    }

    @Test
    fun rediscoverAllowsUnknownDatesAndChangesDaily() {
        val lifetime = (1..10).map { LifetimeArtist("a$it", "A$it", 100L, null) }
        val picks = (0L until 30).map { MixPlanner.rediscover(lifetime, emptySet(), now, 1, it).single().id }
        assertTrue(picks.distinct().size > 3)
        assertEquals(picks[0], MixPlanner.rediscover(lifetime, emptySet(), now, 1, 0).single().id)
    }

    @Test
    fun rediscoverIgnoresArtistsPlayedWithinFortyFiveDays() {
        val edge = listOf(LifetimeArtist("a", "A", 10, now - 44 * DAY_MS), LifetimeArtist("b", "B", 10, now - 46 * DAY_MS))
        assertEquals(listOf("b"), MixPlanner.rediscover(edge, emptySet(), now, 2, day).map { it.id })
    }

    // Assembling a mix

    @Test
    fun aMixHasAtMostFiftySongsTenFromTheSeedAndFiveFromAnyOther() {
        val mix = MixPlanner.assemble(songs("seed", 30), emptyList(), (1..20).flatMap { songs("sim$it", 10) }, emptyList(), emptySet(), emptySet(), day, 0)
        assertEquals(MixPlanner.MIX_SIZE, mix.size)
        val counts = mix.groupingBy { it.artistId }.eachCount()
        assertEquals(MixPlanner.SEED_SONGS, counts["seed"])
        assertTrue(counts.filterKeys { it != "seed" }.values.all { it <= MixPlanner.PER_ARTIST })
        assertEquals(mix.size, mix.map { it.id }.distinct().size)
    }

    @Test
    fun likedSongsAreAddedButCapped() {
        val liked = (1..30).map { song("liked-$it", "fan$it") }
        val mix = MixPlanner.assemble(emptyList(), liked, emptyList(), emptyList(), emptySet(), emptySet(), day, 0)
        assertEquals(MixPlanner.LIKED_SONGS, mix.size)
    }

    @Test
    fun playedLatelyAndUsedSongsAreSkipped() {
        val seedSongs = songs("seed", 4)
        val mix = MixPlanner.assemble(seedSongs, emptyList(), emptyList(), emptyList(), setOf("seed-1"), setOf("seed-2"), day, 0)
        assertEquals(setOf("seed-3", "seed-4"), mix.map { it.id }.toSet())
    }

    @Test
    fun theFillIsUsedOnlyToTopUp() {
        val similar = (1..10).flatMap { songs("sim$it", 5) }
        val full = MixPlanner.assemble(emptyList(), emptyList(), similar, songs("fill", 5), emptySet(), emptySet(), day, 0)
        assertFalse(full.any { it.artistId == "fill" })
        val short = MixPlanner.assemble(emptyList(), emptyList(), songs("sim", 3), songs("fill", 5), emptySet(), emptySet(), day, 0)
        assertEquals(8, short.size)
    }

    @Test
    fun aMixIsTheSameAllDayAndDiffersByDayAndSalt() {
        val pool = (1..20).flatMap { songs("a$it", 5) }
        fun mix(d: Long, salt: Int) = MixPlanner.assemble(emptyList(), emptyList(), pool, emptyList(), emptySet(), emptySet(), d, salt).map { it.id }
        assertEquals(mix(day, 0), mix(day, 0))
        assertNotEquals(mix(day, 0), mix(day + 1, 0))
        assertNotEquals(mix(day, 0), mix(day, 1))
    }

    @Test
    fun blankIdsAreIgnored() {
        val mix = MixPlanner.assemble(listOf(song("", "seed"), song("ok", "seed")), emptyList(), emptyList(), emptyList(), emptySet(), emptySet(), day, 0)
        assertEquals(listOf("ok"), mix.map { it.id })
    }

    @Test
    fun spreadAvoidsTheSameArtistTwiceInARow() {
        val list = songs("a", 3) + songs("b", 3) + songs("c", 2)
        val spread = MixPlanner.spread(list)
        assertEquals(list.toSet(), spread.toSet())
        assertTrue(spread.zipWithNext().none { (x, y) -> x.artistId == y.artistId })
    }

    @Test
    fun spreadNeverRepeatsWhenItCanBeAvoided() {
        val list = songs("a", 5) + songs("b", 4) + songs("c", 1)
        assertTrue(MixPlanner.spread(list).zipWithNext().none { (x, y) -> x.artistId == y.artistId })
    }

    @Test
    fun deepCutsTakeUpToTenPerArtistByDefault() {
        val catalogue = (1..15).map { song("u$it", "a", plays = 0) }
        assertEquals(10, MixPlanner.deepCuts(catalogue, emptySet(), day).size)
    }

    @Test
    fun spreadKeepsEverySongWhenOneArtistDominates() {
        val spread = MixPlanner.spread(songs("a", 4) + songs("b", 1))
        assertEquals(5, spread.size)
    }

    @Test
    fun songsWithoutAnArtistIdAreGroupedByName() {
        val a = Child("1").apply { artist = "Mira" }
        val b = Child("2").apply { artist = "mira" }
        assertEquals(MixPlanner.artistKey(a), MixPlanner.artistKey(b))
    }

    // Deep cuts and naming

    @Test
    fun deepCutsAreOnlyUnplayedSongsFourPerArtist() {
        val catalogue = (1..6).map { song("p$it", "a", plays = 3) } + (1..6).map { song("u$it", "a", plays = 0) } +
            (1..3).map { song("n$it", "b", plays = null) }
        val deep = MixPlanner.deepCuts(catalogue, setOf("n1"), day, perArtist = 4)
        assertEquals(6, deep.size)
        assertTrue(deep.none { it.id.startsWith("p") || it.id == "n1" })
        assertEquals(4, deep.count { it.artistId == "a" })
    }

    @Test
    fun leadArtistsPutTheSeedFirstThenTheMostPresent() {
        val list = songs("x", 1) + songs("y", 3) + songs("z", 2) + songs("w", 1)
        assertEquals(listOf("Name x", "Name y", "Name z"), MixPlanner.leadArtists(list, "Name x"))
        assertEquals(listOf("Name y", "Name z", "Name x"), MixPlanner.leadArtists(list, "Absent"))
        assertEquals(listOf("Name y", "Name z"), MixPlanner.leadArtists(list, null, 2))
    }

    @Test
    fun theDayTurnsOverAtLocalMidnight() {
        val zone = TimeZone.getTimeZone("GMT+05:30")
        val midnight = 1_800_018_000_000L - 1_800_018_000_000L % DAY_MS - zone.rawOffset + DAY_MS
        assertEquals(MixPlanner.dayOf(midnight - 1, zone) + 1, MixPlanner.dayOf(midnight, zone))
        assertEquals(MixPlanner.dayOf(midnight, zone), MixPlanner.dayOf(midnight + DAY_MS - 1, zone))
    }
}
