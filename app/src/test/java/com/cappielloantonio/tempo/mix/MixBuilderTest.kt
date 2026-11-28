package com.cappielloantonio.tempo.mix

import com.cappielloantonio.tempo.mix.MixPlanner.DAY_MS
import com.cappielloantonio.tempo.subsonic.models.Child
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Building the day's mixes from a fake library: which sources it asks and how it falls back. */
class MixBuilderTest {
    private val now = 1_800_000_000_000L

    private fun song(id: String, artist: String, genre: String? = null, plays: Long? = 1) =
        Child(id).apply { artistId = artist; this.artist = "Name $artist"; this.genre = genre; playCount = plays }

    private fun catalogue(artist: String, n: Int = 30, plays: Long? = 1) = (1..n).map { song("$artist-$it", artist, "Rock", plays) }

    /** A library where every artist has songs, and asks are recorded. */
    private open inner class FakeSource : MixSource {
        val asked = mutableListOf<String>()
        var plays = (1..5).flatMap { a -> List(6 - a) { i -> Play("p$a-$i", "a$a", "Name a$a", "Rock", now - (i + 1) * DAY_MS) } }
        var lifetime = listOf(LifetimeArtist("old", "Name old", 900, now - 200 * DAY_MS))
        var audioMuse = false
        var audioMuseArtists: List<Pair<String, String>>? = listOf("am1" to "Name am1", "am2" to "Name am2")
        var serverSimilar: (String) -> List<Child> = { id -> (1..12).flatMap { catalogue("$id-sim$it", 6) } }
        var top: (String) -> List<Child> = { name -> catalogue(name.removePrefix("Name "), 20) }
        var liked = listOf<Child>()
        var unplayed = false

        override fun recentPlays(now: Long) = plays
        override fun lifetimeArtists() = lifetime
        override fun likedSongs() = liked.also { asked += "liked" }
        override fun topSongs(artistName: String, count: Int) = top(artistName).take(count).also { asked += "top:$artistName" }
        override fun artistSongs(artistId: String, albums: Int) = catalogue(artistId, 12, if (unplayed) 0 else 1).map { Child("$artistId-cat-${it.id}").apply { this.artistId = artistId; artist = "Name $artistId"; playCount = it.playCount } }.also { asked += "albums:$artistId" }
        override fun useAudioMuse() = audioMuse
        override fun audioMuseSimilarArtists(artistId: String, count: Int) = audioMuseArtists.also { asked += "audiomuse:$artistId" }
        override fun serverSimilarSongs(artistId: String, count: Int) = serverSimilar(artistId).also { asked += "similar:$artistId" }
        override fun genreSongs(genre: String, count: Int) = catalogue("genre-$genre", count).also { asked += "genre:$genre" }
        override fun randomSongs(count: Int) = catalogue("random", count).also { asked += "random" }
    }

    private fun daily(mixes: List<BuiltMix>) = mixes.filter { it.kind == MixKind.DAILY }

    @Test
    fun threeDailyMixesAroundRecentArtistsNumberedFromOne() {
        val mixes = MixBuilder(FakeSource()).build(now)
        val days = daily(mixes)
        assertEquals(listOf(1, 2, 3), days.map { it.number })
        assertTrue(days.all { it.songs.size == MixPlanner.MIX_SIZE })
        assertTrue(days.all { it.artist in (1..5).map { a -> "Name a$a" } })
        assertTrue("the seed leads its mix", days.all { it.leads.first() == it.artist })
    }

    @Test
    fun theSameDayBuildsTheSameMixes() {
        fun ids(m: List<BuiltMix>) = m.map { Triple(it.kind, it.artist, it.songs.map { s -> s.id }) }
        assertEquals(ids(MixBuilder(FakeSource()).build(now)), ids(MixBuilder(FakeSource()).build(now + 1000)))
    }

    @Test
    fun noSongIsInTwoMixes() {
        val all = MixBuilder(FakeSource()).build(now).flatMap { it.songs.map { s -> s.id } }
        assertEquals(all.size, all.distinct().size)
    }

    @Test
    fun songsPlayedInTheLastThreeDaysAreLeftOut() {
        val source = FakeSource()
        source.top = { name -> listOf(song("fresh", name.removePrefix("Name "))) + catalogue(name.removePrefix("Name "), 20) }
        source.plays = source.plays + Play("fresh", "a1", "Name a1", null, now - DAY_MS)
        assertFalse(MixBuilder(source).build(now).any { m -> m.songs.any { it.id == "fresh" } })
    }

    @Test
    fun theServerSettingAsksTheServerForSimilarSongs() {
        val source = FakeSource()
        val days = daily(MixBuilder(source).build(now))
        assertFalse(source.asked.any { it.startsWith("audiomuse") })
        assertTrue(days.all { m -> m.songs.any { it.artistId!!.contains("-sim") } })
    }

    @Test
    fun theAudioMuseSettingBuildsFromItsSimilarArtists() {
        val source = FakeSource().apply { audioMuse = true }
        val days = daily(MixBuilder(source).build(now))
        assertTrue(source.asked.any { it.startsWith("audiomuse:") })
        assertFalse(source.asked.any { it.startsWith("similar:") })
        assertTrue(days.any { m -> m.songs.any { it.artistId == "am1" } })
        assertTrue(days.all { m -> m.songs.none { it.artistId!!.contains("-sim") } })
        assertTrue(source.asked.contains("top:Name am1"))
    }

    @Test
    fun anUnreachableAudioMuseFallsBackToTheServer() {
        val source = FakeSource().apply { audioMuse = true; audioMuseArtists = null }
        MixBuilder(source).build(now)
        assertTrue(source.asked.any { it.startsWith("similar:") })
    }

    @Test
    fun audioMuseNamingOnlyTheArtistItselfFallsBackToTheServer() {
        val source = object : FakeSource() {
            override fun audioMuseSimilarArtists(artistId: String, count: Int) = listOf(artistId to "Name $artistId").also { asked += "audiomuse:$artistId" }
        }.apply { audioMuse = true }
        MixBuilder(source).build(now)
        assertTrue(source.asked.any { it.startsWith("audiomuse:") })
        assertTrue(source.asked.any { it.startsWith("similar:") })
    }

    @Test
    fun withoutLastFmTheArtistsOwnAlbumsAreUsed() {
        val source = FakeSource().apply { top = { emptyList() } }
        val days = daily(MixBuilder(source).build(now))
        assertTrue(source.asked.any { it.startsWith("albums:a") })
        assertTrue(days.all { m -> m.songs.any { it.id.contains("-cat-") } })
    }

    @Test
    fun noSimilarDataFillsFromTheGenre() {
        val source = FakeSource().apply { serverSimilar = { emptyList() } }
        val days = daily(MixBuilder(source).build(now))
        assertTrue(source.asked.contains("genre:Rock"))
        assertTrue(days.all { m -> m.songs.any { it.artistId == "genre-Rock" } })
        assertFalse(source.asked.contains("random"))
    }

    @Test
    fun noGenreAndNoSimilarFillsFromTheWholeLibrary() {
        val source = FakeSource().apply {
            serverSimilar = { emptyList() }
            top = { name -> (1..20).map { song("${name}-$it", name.removePrefix("Name ")) } }
            plays = plays.map { it.copy(genre = null) }
        }
        MixBuilder(source).build(now)
        assertTrue(source.asked.contains("random"))
    }

    @Test
    fun likedSongsFromTheSeedOrSimilarArtistsJoinTheMix() {
        val source = FakeSource()
        source.liked = listOf(song("liked-near", "a1-sim1"), song("liked-far", "stranger"))
        val all = MixBuilder(source).build(now).flatMap { it.songs.map { s -> s.id } }
        assertTrue(source.asked.count { it == "liked" } == 1)
        assertFalse(all.contains("liked-far"))
    }

    @Test
    fun nothingPlayedLatelyFallsBackToAllTimeFavourites() {
        val source = FakeSource().apply {
            plays = emptyList()
            lifetime = listOf(LifetimeArtist("fav", "Name fav", 500, now - DAY_MS), LifetimeArtist("fav2", "Name fav2", 300, now - DAY_MS))
        }
        val days = daily(MixBuilder(source).build(now))
        assertEquals(setOf("Name fav", "Name fav2"), days.map { it.artist }.toSet())
    }

    @Test
    fun aMixTooSmallIsDropped() {
        val source = FakeSource().apply {
            top = { emptyList() }; serverSimilar = { emptyList() }
            plays = plays.map { it.copy(genre = null) }
        }
        val tiny = object : MixSource by source {
            override fun artistSongs(artistId: String, albums: Int) = catalogue(artistId, 3)
            override fun randomSongs(count: Int) = emptyList<Child>()
        }
        assertTrue(MixBuilder(tiny).build(now).isEmpty())
    }

    @Test
    fun rediscoverIsBuiltAroundAnOldFavourite() {
        val mixes = MixBuilder(FakeSource()).build(now)
        val old = mixes.single { it.kind == MixKind.REDISCOVER }
        assertEquals("Name old", old.artist)
        assertTrue(old.songs.any { it.artistId == "old" })
    }

    @Test
    fun anArtistPlayedLatelyIsNotRediscovered() {
        val source = FakeSource().apply { lifetime = listOf(LifetimeArtist("a1", "Name a1", 900, null)) }
        assertTrue(MixBuilder(source).build(now).none { it.kind == MixKind.REDISCOVER })
    }

    @Test
    fun deepCutsAreUnplayedSongsFromFavourites() {
        val source = FakeSource().apply { unplayed = true }
        val deep = MixBuilder(source).build(now).single { it.kind == MixKind.DEEP_CUTS }
        assertTrue(deep.songs.all { (it.playCount ?: 0) == 0L })
        assertTrue(source.asked.count { it.startsWith("albums:") } <= MixBuilder.DEEP_CUT_ARTISTS)
    }

    @Test
    fun noUnplayedSongsMeansNoDeepCuts() {
        assertTrue(MixBuilder(FakeSource()).build(now).none { it.kind == MixKind.DEEP_CUTS })
    }

    @Test
    fun theDeckOrderIsDailyThenRediscoverThenDeepCuts() {
        val kinds = MixBuilder(FakeSource().apply { unplayed = true }).build(now).map { it.kind }
        assertEquals(listOf(MixKind.DAILY, MixKind.DAILY, MixKind.DAILY, MixKind.REDISCOVER, MixKind.DEEP_CUTS), kinds)
    }

    @Test
    fun anEmptyLibraryBuildsNothing() {
        val empty = object : MixSource {
            override fun recentPlays(now: Long) = emptyList<Play>()
            override fun lifetimeArtists() = emptyList<LifetimeArtist>()
            override fun likedSongs() = emptyList<Child>()
            override fun topSongs(artistName: String, count: Int) = emptyList<Child>()
            override fun artistSongs(artistId: String, albums: Int) = emptyList<Child>()
            override fun useAudioMuse() = false
            override fun audioMuseSimilarArtists(artistId: String, count: Int): List<Pair<String, String>>? = null
            override fun serverSimilarSongs(artistId: String, count: Int) = emptyList<Child>()
            override fun genreSongs(genre: String, count: Int) = emptyList<Child>()
            override fun randomSongs(count: Int) = emptyList<Child>()
        }
        assertTrue(MixBuilder(empty).build(now).isEmpty())
    }
}
