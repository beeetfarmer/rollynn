package com.cappielloantonio.tempo.ui.home

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.cappielloantonio.tempo.model.PlayLog
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.ItemDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.cappielloantonio.tempo.util.Constants
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import kotlin.math.hypot

/** Home's words and placements, away from the views. Thursday 27 Nov 2025 stands in for today. */
@Config(qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class HomeDataTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val zone = TimeZone.getDefault()

    @Before
    fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    private fun at(day: Int, hour: Int = 12, minute: Int = 0, month: Int = Calendar.NOVEMBER, year: Int = 2025) =
        Calendar.getInstance().apply { clear(); set(year, month, day, hour, minute) }.timeInMillis

    private val now get() = at(27, 18, 30)

    // Words

    @Test
    fun theContextLineNamesTheDayAndPartOfIt() {
        assertEquals("Thursday morning", HomeData.contextLine(context, at(27, 5)))
        assertEquals("Thursday morning", HomeData.contextLine(context, at(27, 11, 59)))
        assertEquals("Thursday afternoon", HomeData.contextLine(context, at(27, 12)))
        assertEquals("Thursday evening", HomeData.contextLine(context, at(27, 17)))
        assertEquals("Thursday night", HomeData.contextLine(context, at(27, 21)))
        assertEquals("Thursday night", HomeData.contextLine(context, at(27, 2)))
    }

    @Test
    fun durationsRoundToMinutesAndShowHoursPastAnHour() {
        assertEquals("0 min", HomeData.duration(context, 0))
        assertEquals("1 min", HomeData.duration(context, 50))
        assertEquals("26 min", HomeData.duration(context, 26 * 60 + 10))
        assertEquals("1 hr 0 min", HomeData.duration(context, 3600))
        assertEquals("3 hr 12 min", HomeData.duration(context, 3 * 3600 + 12 * 60))
        assertEquals("0 min", HomeData.duration(context, -40))
    }

    @Test
    fun daysAgoCountsCalendarDaysNotHours() {
        assertEquals(0, HomeData.daysAgo(at(27, 0, 1), now))
        assertEquals(1, HomeData.daysAgo(at(26, 23, 59), now))
        assertEquals(7, HomeData.daysAgo(at(20), now))
    }

    @Test
    fun releaseDaysReadLikeTheSpec() {
        assertEquals("Today", HomeData.releaseDay(context, at(27, 1), now))
        assertEquals("Yesterday", HomeData.releaseDay(context, at(26), now))
        assertEquals("Monday", HomeData.releaseDay(context, at(24), now))
        assertEquals("Friday", HomeData.releaseDay(context, at(21), now))
        assertEquals("Last Thursday", HomeData.releaseDay(context, at(20), now))
        assertEquals("Last Friday", HomeData.releaseDay(context, at(14), now))
        assertEquals("Nov 13", HomeData.releaseDay(context, at(13), now))
    }

    @Test
    fun lastPlayedSaysHoursThenDays() {
        assertEquals("1 hr ago", HomeData.lastPlayed(context, now - 10 * 60_000, now))
        assertEquals("2 hr ago", HomeData.lastPlayed(context, now - 2 * 3_600_000, now))
        assertEquals("Today", HomeData.lastPlayed(context, at(27, 1), now))
        assertEquals("Yesterday", HomeData.lastPlayed(context, at(26), now))
        assertEquals("Monday", HomeData.lastPlayed(context, at(24), now))
        assertEquals("Nov 1", HomeData.lastPlayed(context, at(1), now))
    }

    @Test
    fun addedSaysDaysThenLastWeekThenADate() {
        assertEquals("Today", HomeData.added(context, at(27), now))
        assertEquals("Yesterday", HomeData.added(context, at(26), now))
        assertEquals("3 days ago", HomeData.added(context, at(24), now))
        assertEquals("Last week", HomeData.added(context, at(18), now))
        assertEquals("Nov 2", HomeData.added(context, at(2), now))
    }

    @Test
    fun theAddedBadgeCoversTwoWeeksThenStops() {
        assertEquals("Today", HomeData.addedBadge(context, at(27), now))
        assertEquals("3 days ago", HomeData.addedBadge(context, at(24), now))
        assertEquals("Last week", HomeData.addedBadge(context, at(14), now))
        assertEquals(null, HomeData.addedBadge(context, at(13), now))
        assertEquals(null, HomeData.addedBadge(context, at(2), now))
    }

    @Test
    fun initialsTakeTheFirstTwoWords() {
        assertEquals("MW", HomeData.initials("Midnight Wolves"))
        assertEquals("AH", HomeData.initials("a-ha hits"))
        assertEquals("C", HomeData.initials("cher"))
        assertEquals("", HomeData.initials(null))
        assertEquals("", HomeData.initials("   "))
    }

    // History

    private fun p(song: String, at: Long, title: String = "Song $song") = HomeData.Play(song, title, "Artist", "Album", "al", "c", 200, at)

    @Test
    fun recentPlaysAreNewestFirstAndCapped() {
        val plays = (1..30).map { p("s$it", at(27, 0, it)) }

        val recent = HomeData.recentPlays(plays.shuffled(java.util.Random(1)), 20)

        assertEquals(20, recent.size)
        assertEquals("s30", recent.first().songId)
        assertEquals("s11", recent.last().songId)
    }

    @Test
    fun aPlayLoggedHereAndReportedByTheServerCountsOnce() {
        val recent = HomeData.recentPlays(listOf(p("x", at(27, 9, 0)), p("x", at(27, 9, 4)), p("y", at(27, 9, 10))), 20)

        assertEquals(listOf("y", "x"), recent.map { it.songId })
    }

    @Test
    fun aSongHeardAgainLaterShowsAgain() {
        val recent = HomeData.recentPlays(listOf(p("x", at(27, 9)), p("y", at(27, 10)), p("x", at(27, 11))), 20)

        assertEquals(listOf("x", "y", "x"), recent.map { it.songId })
    }

    private fun logged(song: String, at: Long) =
        PlayLog(songId = song, title = "Logged $song", artist = "Artist", artistId = "ar", album = "Album", albumId = "al", coverArtId = "c", duration = 200, playedAt = at)

    private fun historyOf(log: List<PlayLog>, server: List<Pair<Child, Long>>, limit: Int, oneLibrary: Boolean = false,
                          liked: () -> List<Child> = { emptyList() }) = HomeData.lastPlayedSongs(log, server, limit, oneLibrary, liked)

    @Test
    fun theHistoryListOfOneLibraryLeavesOutSongsTheServerDoesNotHaveInIt() {
        val log = listOf(logged("in", at(27, 11)), logged("elsewhere", at(27, 10)))
        val server = listOf(Child("in") to at(20), Child("other device") to at(21))

        val songs = historyOf(log, server, 500, oneLibrary = true) { throw AssertionError("nothing to look up") }
        assertEquals(listOf("in", "other device"), songs.map { it.id })
        assertEquals("the log's later play still counts", at(27, 11), songs[0].playedAt)
        assertEquals(listOf("in", "elsewhere", "other device"), historyOf(log, server, 500).map { it.id })
        assertEquals("no list from the server: better all than none", listOf("in", "elsewhere"),
            historyOf(log, emptyList(), 500, oneLibrary = true).map { it.id })
    }

    @Test
    fun songsOnlyInTheLogGetTheirLikeAndRating() {
        val date = Date()
        val likes = { listOf(Child("a", starred = date, userRating = 5), Child("s", starred = date, userRating = 1)) }
        val songs = historyOf(listOf(logged("a", at(27)), logged("b", at(26))), listOf(Child("s", userRating = 3) to at(25)), 500, liked = likes)

        assertEquals(listOf("a", "b", "s"), songs.map { it.id })
        assertEquals(listOf(date, null, null), songs.map { it.starred })
        assertEquals("the server's own copy is left alone", listOf(5, null, 3), songs.map { it.userRating })
    }

    @Test
    fun theHistoryListMergesTheLogAndTheServerNewestFirst() {
        val songs = historyOf(
            listOf(logged("here", at(27, 9)), logged("older", at(3))),
            listOf(Child("there", title = "There") to at(27, 11), Child("old", title = "Old") to at(20)), 500)

        assertEquals(listOf("there", "here", "old", "older"), songs.map { it.id })
        assertEquals(listOf(at(27, 11), at(27, 9), at(20), at(3)), songs.map { it.playedAt })
    }

    @Test
    fun theHistoryListHasEachSongOnceAtItsLatestPlayWithTheServersDetails() {
        val liked = Date()
        fun server() = Child("x", title = "Server x", suffix = "flac", userRating = 4, starred = liked, artistId = "ar")
        val log = listOf(logged("x", at(27, 11)), logged("y", at(27, 10)), logged("x", at(20)))

        // Played here since the server last heard of it, such as offline.
        val ahead = historyOf(log, listOf(server() to at(26)), 500)
        assertEquals(listOf("x", "y"), ahead.map { it.id })
        assertEquals(at(27, 11), ahead[0].playedAt)
        assertEquals(listOf("Server x", "flac", 4, liked), ahead[0].run { listOf(title, suffix, userRating, starred) })

        // Played on another device since.
        val behind = historyOf(log, listOf(server() to at(27, 12)), 500)
        assertEquals(at(27, 12), behind[0].playedAt)
    }

    @Test
    fun theHistoryListComesFromTheLogAloneWhenTheServerHasNone() {
        val song = historyOf(listOf(logged("x", at(27))), emptyList(), 500).single()

        assertEquals(listOf("x", "Logged x", "ar", "al", "c", 200), song.run { listOf(id, title, artistId, albumId, coverArtId, duration) })
        assertEquals(at(27), song.playedAt)
        assertTrue(historyOf(emptyList(), emptyList(), 500).isEmpty())
    }

    @Test
    fun theHistoryListIsCappedAtTheNewestSongs() {
        val songs = historyOf((1..30).map { logged("l$it", at(20, 0, it)) },
            (1..30).map { Child("s$it") to at(21, 0, it) }, 40)

        assertEquals(40, songs.size)
        assertEquals("s30", songs.first().id)
        assertEquals("l21", songs.last().id)
    }

    @Test
    fun aPlayBecomesAPlayableSong() {
        val song = p("x", at(27)).toChild()

        assertEquals("x", song.id)
        assertEquals("Song x", song.title)
        assertEquals("Artist", song.artist)
        assertEquals("al", song.albumId)
        assertEquals(200, song.duration)
        assertEquals(Constants.MEDIA_TYPE_MUSIC, song.type)
    }

    @Test
    fun playTimesSayTheTimeThenTheDay() {
        assertEquals("4:05 PM", HomeData.playedAt(context, at(27, 16, 5), now))
        assertEquals("Yesterday, 9:30 AM", HomeData.playedAt(context, at(26, 9, 30), now))
        assertEquals("Monday, 8:00 PM", HomeData.playedAt(context, at(24, 20), now))
        assertEquals("Nov 2, 7:15 AM", HomeData.playedAt(context, at(2, 7, 15), now))
    }

    // Playlists

    private fun playlist(id: String, name: String, changed: Int = 0, created: Int = 0, songs: Int = 0) =
        com.cappielloantonio.tempo.subsonic.models.Playlist(id = id).apply {
            this.name = name
            this.changed = Date(at(changed.coerceAtLeast(1)))
            this.created = Date(at(created.coerceAtLeast(1)))
            this.songCount = songs
        }

    private val lists = listOf(
        playlist("1", "rock", changed = 20, created = 3, songs = 5),
        playlist("2", "Ambient", changed = 25, created = 1, songs = 50),
        playlist("3", "jazz", changed = 10, created = 9, songs = 12),
        playlist("4", "Chill", changed = 5, created = 7, songs = 1),
    )

    private fun names(order: String?, pinned: Set<String> = emptySet()) = HomeData.sortPlaylists(lists, pinned, order).map { it.name }

    @Test
    fun playlistsAreAlphabeticalIgnoringCaseByDefault() {
        assertEquals(listOf("Ambient", "Chill", "jazz", "rock"), names(null))
        assertEquals(listOf("Ambient", "Chill", "jazz", "rock"), names(Constants.PLAYLIST_ORDER_BY_NAME))
        assertEquals(listOf("Ambient", "Chill", "jazz", "rock"), names("SOMETHING_OLD"))
    }

    @Test
    fun pinnedPlaylistsComeFirstInTheChosenOrder() {
        val pinned = setOf("1", "4", "3")

        assertEquals(listOf("Chill", "jazz", "rock", "Ambient"), names(Constants.PLAYLIST_ORDER_BY_NAME, pinned))
        assertEquals(listOf("rock", "jazz", "Chill", "Ambient"), names(Constants.PLAYLIST_ORDER_BY_UPDATED, pinned))
        assertEquals(listOf("jazz", "Chill", "rock", "Ambient"), names(Constants.PLAYLIST_ORDER_BY_CREATED, pinned))
        assertEquals(listOf("jazz", "rock", "Chill", "Ambient"), names(Constants.PLAYLIST_ORDER_BY_SONGS, pinned))
    }

    @Test
    fun otherOrdersApplyToEveryPlaylist() {
        assertEquals(listOf("Ambient", "rock", "jazz", "Chill"), names(Constants.PLAYLIST_ORDER_BY_UPDATED))
        assertEquals(listOf("Ambient", "jazz", "rock", "Chill"), names(Constants.PLAYLIST_ORDER_BY_SONGS))
    }

    @Test
    fun randomKeepsPinnedFirstAndStaysPutBetweenRedraws() {
        val pinned = setOf("2")
        val once = HomeData.sortPlaylists(lists, pinned, Constants.PLAYLIST_ORDER_BY_RANDOM, seed = 42)
        val again = HomeData.sortPlaylists(lists.asReversed(), pinned, Constants.PLAYLIST_ORDER_BY_RANDOM, seed = 42)

        assertEquals("Ambient", once.first().name)
        assertEquals(once, again)
        assertEquals(lists.toSet(), once.toSet())
    }

    // Bubbles

    @Test
    fun bubblesAreSizedByPlaysAndFitWithoutTouching() {
        val bubbles = HomeData.bubbles(listOf(100, 60, 40, 20, 10, 5), 358f, 244f)

        assertEquals(6, bubbles.size)
        assertEquals(132f, bubbles.first().size, 0.01f)
        assertTrue(bubbles.zipWithNext().all { (a, b) -> a.size >= b.size })
        bubbles.forEach { assertTrue("$it", it.x >= 0 && it.y >= 0 && it.x + it.size <= 358f && it.y + it.size <= 244f) }
        for (i in bubbles.indices) for (j in i + 1 until bubbles.size) {
            val a = bubbles[i]; val b = bubbles[j]
            val gap = hypot(a.x + a.size / 2 - b.x - b.size / 2, a.y + a.size / 2 - b.y - b.size / 2) - (a.size + b.size) / 2
            assertTrue("$a and $b touch", gap >= 6f)
        }
    }

    @Test
    fun aNarrowScreenShrinksTheBubblesToFitThemAll() {
        val bubbles = HomeData.bubbles(listOf(100, 90, 80, 70, 60, 50), 240f, 244f)

        assertEquals(6, bubbles.size)
        assertTrue(bubbles.first().size < 132f)
        bubbles.forEach { assertTrue(it.x + it.size <= 240f) }
    }

    @Test
    fun noPlaysMeansNoBubblesAndZeroCountsStillShow() {
        assertTrue(HomeData.bubbles(emptyList(), 358f, 244f).isEmpty())
        assertEquals(50f, HomeData.bubbles(listOf(0, 0), 358f, 244f).first().size, 0.01f)
    }

    // New releases

    private fun album(name: String, created: Long?, types: List<String>? = null, release: ItemDate? = null) =
        AlbumID3(id = name, name = name, artist = "Artist", created = created?.let(::Date), releaseTypes = types, releaseDate = release)

    @Test
    fun albumsGroupByDayNewestFirst() {
        val days = HomeData.releaseDays(context, listOf(
            album("old", at(24, 8)), album("new", at(27, 9)), album("newer", at(27, 15)), album("undated", null),
        ), now)

        assertEquals(listOf("Today", "Monday"), days.map { it.label })
        assertEquals(listOf(listOf("newer", "new"), listOf("old")), days.map { d -> d.albums.map { it.name } })
        assertEquals(listOf(0, 3), days.map { it.daysAgo })
    }

    @Test
    fun aFullReleaseDateWinsOverTheAddedDate() {
        val days = HomeData.releaseDays(context, listOf(album("x", at(27), release = ItemDate(year = 2025, month = 11, day = 26))), now)
        assertEquals("Yesterday", days.single().label)
    }

    @Test
    fun releaseKindsReadAlbumSingleOrEp() {
        assertEquals("Artist, album", HomeData.releaseKind(context, album("a", null)))
        assertEquals("Artist, single", HomeData.releaseKind(context, album("a", null, listOf("Single"))))
        assertEquals("Artist, EP", HomeData.releaseKind(context, album("a", null, listOf("EP"))))
    }

    // Flashback and Best of

    @Test
    fun aYearAgoIsTheMondayToSundayWeekAYearBack() {
        val week = HomeData.weekAgo(now, 1)

        // 27 Nov 2024 was a Wednesday, so its week ran Monday the 25th to Sunday 1 December.
        assertEquals(at(25, 0, year = 2024), week.first)
        assertEquals(at(2, 0, month = Calendar.DECEMBER, year = 2024), week.last + 1)
        assertEquals(at(27, 0, year = 2023), HomeData.weekAgo(now, 2).first) // already a Monday
        assertEquals(Calendar.MONDAY, Calendar.getInstance().apply { timeInMillis = week.first }.get(Calendar.DAY_OF_WEEK))
    }

    @Test
    fun weekLabelsNameBothEndsAndTheYear() {
        assertEquals("Nov 18 to Nov 24, 2024", HomeData.weekLabel(context, HomeData.weekAgo(at(20), 1)))
        assertEquals("Nov 25 to Dec 1, 2024", HomeData.weekLabel(context, HomeData.weekAgo(now, 1)))
    }

    @Test
    fun aYearRunsFromJanuaryToJanuary() {
        val year = HomeData.year(2025)
        assertEquals(at(1, 0, month = Calendar.JANUARY), year.first)
        assertEquals(at(1, 0, month = Calendar.JANUARY, year = 2026), year.last + 1)
        assertFalse(at(1, 0, month = Calendar.JANUARY, year = 2026) in year)
    }

    @Test
    fun discoveryNeverPicksTheArtistShowingWhenThereIsAnother() {
        val pool = listOf("a", "b", "c")
        repeat(50) { seed ->
            val next = HomeData.nextDiscovery(pool, "b", kotlin.random.Random(seed))
            assertTrue(next in setOf("a", "c"))
        }
    }

    @Test
    fun discoveryReachesEveryOtherArtistInThePool() {
        val pool = listOf("a", "b", "c", "d")
        val seen = (0 until 200).map { HomeData.nextDiscovery(pool, "a", kotlin.random.Random(it)) }.toSet()
        assertEquals(setOf("b", "c", "d"), seen)
    }

    @Test
    fun discoveryWithOneArtistKeepsShowingIt() {
        assertEquals("a", HomeData.nextDiscovery(listOf("a"), "a"))
        assertEquals("a", HomeData.nextDiscovery(listOf("a", "a", null), "a"))
    }

    @Test
    fun discoveryWithNothingShowingPicksFromThePool() {
        assertTrue(HomeData.nextDiscovery(listOf("a", "b"), null) in setOf("a", "b"))
    }

    @Test
    fun anEmptyDiscoveryPoolPicksNobody() {
        assertEquals(null, HomeData.nextDiscovery(emptyList(), null))
        assertEquals(null, HomeData.nextDiscovery(listOf(null), "a"))
    }
}
