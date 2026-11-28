package com.cappielloantonio.tempo.ui.home

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.core.os.bundleOf
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlayLog
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.fragment.SongPageTestSupport
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/** The redesigned Home: header, sections in the Edit Home order, the footer card and the Edit Home sheet. */
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    private val page = SongPageTestSupport()
    private val activity get() = page.activity

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "maya")
        Preferences.setHomeSectorList(null)
        HomeSections.Kept.results.clear()
    }

    private fun start(vararg layout: HomeSection) {
        if (layout.isNotEmpty()) Preferences.setHomeSectorList(HomeLayout.toStored(layout.toList()))
        page.start()
        // Without a saved login the app opens on the login screen.
        activity.navController.navigate(R.id.homeFragment)
        page.settle()
    }

    @After
    fun tearDown() {
        EditHomeSheet.latest?.dismiss()
        page.stop()
        Preferences.setHomeSectorList(null)
        HomeLayout.reload()
    }

    private fun string(id: Int, vararg args: Any) = activity.getString(id, *args)

    private fun <T : View> view(id: Int): T = page.current().requireView().findViewById(id)

    private val sections get() = view<LinearLayout>(R.id.home_sections)

    /** The ids of the sections on the page, in order, and which of them show. */
    private fun order() = (0 until sections.childCount).map { sections.getChildAt(it).tag as String }

    private fun section(s: HomeSection): View = (0 until sections.childCount).map { sections.getChildAt(it) }.first { it.tag == s.id }

    private fun find(root: View, match: (View) -> Boolean): View? {
        if (match(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), match)?.let { return it }
        return null
    }

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView && v.isShown) out += v.text.toString()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun log(song: String, at: Long, album: String = "al-$song") = AppTestEnv.db.playLogDao().insert(
        PlayLog(songId = song, title = "Song $song", artist = "Artist", artistId = "ar", album = "Album $song", albumId = album,
            coverArtId = "c", duration = 200, playedAt = at, server = Preferences.getServerId()))

    // Header and footer

    @Test
    fun theHeaderShowsTheDayTitleEditAndAvatar() {
        start()

        assertEquals(HomeData.contextLine(activity), view<TextView>(R.id.home_context).text.toString())
        assertEquals("Home", view<TextView>(R.id.toolbar_title).text.toString())
        assertEquals("M", view<TextView>(R.id.home_avatar).text.toString())
        assertEquals(string(R.string.home_edit_title), view<View>(R.id.home_edit_button).contentDescription)
        assertEquals(string(R.string.home_profile), view<View>(R.id.home_avatar).contentDescription)
    }

    @Test
    fun aCustomHomeTitleReplacesHome() {
        AppTestEnv.setPreference("home_screen_title", "Maya's music")
        start()

        assertEquals("Maya's music", view<TextView>(R.id.toolbar_title).text.toString())
    }

    @Test
    fun theStockGreetingOrATurnedOffTitleSaysHome() {
        AppTestEnv.setPreference("home_screen_title", "Welcome Back, Sailor!")
        start()
        assertEquals("Home", view<TextView>(R.id.toolbar_title).text.toString())

        AppTestEnv.setPreference("home_screen_title", "Mine")
        AppTestEnv.setPreference("home_screen_title_enabled", false)
        assertNull(Preferences.getCustomHomeTitle())
    }

    @Test
    fun theHeaderButtonIsTheOnlyWayIntoEditHome() {
        start(HomeSection.LAST_PLAYED, HomeSection.RADIO, HomeSection.SHARES)

        assertNull(find(page.current().requireView()) { it is TextView && it.text == string(R.string.home_edit_title) && it.id != R.id.toolbar_title })
        view<View>(R.id.home_edit_button).performClick()
        page.settle()
        assertNotNull(EditHomeSheet.latest)
    }

    @Test
    fun aLongCustomTitleWrapsSmallerInsteadOfBeingCut() {
        AppTestEnv.setPreference("home_screen_title", "Welcome back, Maximiliana Featherstonehaugh")
        start()

        val title = view<TextView>(R.id.toolbar_title)
        assertEquals("Welcome back, Maximiliana Featherstonehaugh", title.text.toString())
        assertEquals(3, title.maxLines)
        assertEquals(28f, title.textSize / activity.resources.displayMetrics.scaledDensity, 0.01f)
    }

    @Test
    fun longSectionNamesWrapToTwoLines() {
        start(HomeSection.STARRED_ARTISTS)

        val title = find(section(HomeSection.STARRED_ARTISTS)) { it is TextView && it.text == string(R.string.home_name_starred_artists) } as TextView
        assertEquals(2, title.maxLines)
    }

    @Test
    fun theAvatarOpensSettings() {
        start()
        view<View>(R.id.home_avatar).performClick()
        page.settle()

        assertEquals(R.id.settingsFragment, activity.navController.currentDestination!!.id)
    }

    // Sections

    @Test
    fun sectionsFollowTheStoredOrder() {
        start(HomeSection.SHARES, HomeSection.LAST_PLAYED, HomeSection.FLASHBACK)

        assertEquals(listOf(HomeSection.SHARES, HomeSection.LAST_PLAYED, HomeSection.FLASHBACK).map { it.id }, order())
    }

    @Test
    fun noLayoutStoredShowsTheDefaultFourteen() {
        start()

        assertEquals(HomeLayout.DEFAULTS.map { it.id }, order())
    }

    @Test
    fun aChangedLayoutShowsWithoutARestart() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.RADIO)
        val history = section(HomeSection.HISTORY)

        HomeLayout.set(listOf(HomeSection.RADIO, HomeSection.HISTORY, HomeSection.SHARES))
        page.settle()

        assertEquals(listOf(HomeSection.RADIO, HomeSection.HISTORY, HomeSection.SHARES).map { it.id }, order())
        assertTrue("The section is moved, not rebuilt", history === section(HomeSection.HISTORY))
    }

    @Test
    fun sectionsWithNothingToShowStayHidden() {
        start(HomeSection.FLASHBACK, HomeSection.YOUR_TOP_SONGS, HomeSection.BEST_OF, HomeSection.SHARES)

        listOf(HomeSection.FLASHBACK, HomeSection.YOUR_TOP_SONGS, HomeSection.BEST_OF, HomeSection.SHARES).forEach {
            assertEquals("${it.name} shows with no data", View.GONE, section(it).visibility)
        }
    }

    @Test
    fun yourTopSongsComesFromThisYearsPlays() {
        val now = System.currentTimeMillis()
        repeat(3) { log("hit", now - it * 1000L) }
        (1..19).forEach { log("s$it", now - 5000 - it) }
        log("last-year", HomeData.year(Calendar.getInstance().get(Calendar.YEAR) - 1).first + 1000)
        start(HomeSection.YOUR_TOP_SONGS)

        val shown = section(HomeSection.YOUR_TOP_SONGS)
        assertEquals(View.VISIBLE, shown.visibility)
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val words = texts(shown)
        assertTrue(words.toString(), "Your top songs of $year" in words)
        assertTrue(words.toString(), "20" in words && "most played" in words)
    }

    @Test
    fun yourTopSongsSaysWhenThePhoneStartedCounting() {
        val now = System.currentTimeMillis()
        (1..20).forEach { log("s$it", now - it * 1000L) }
        start(HomeSection.YOUR_TOP_SONGS)

        val words = texts(section(HomeSection.YOUR_TOP_SONGS))
        val day = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "dMMM"), java.util.Locale.getDefault())
            .format(java.util.Date(now - 20_000L))
        assertTrue(words.toString(), "Counted on this phone since $day." in words)
    }

    @Test
    fun aWholeYearLoggedSaysThisYear() {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        log("old", HomeData.year(thisYear - 1).first + 1000)
        (1..20).forEach { log("s$it", System.currentTimeMillis() - it * 1000L) }
        start(HomeSection.YOUR_TOP_SONGS)

        assertTrue(string(R.string.home_your_top_subtitle) in texts(section(HomeSection.YOUR_TOP_SONGS)))
    }

    @Test
    fun yourTopSongsWaitsForEnoughPlays() {
        val now = System.currentTimeMillis()
        (1..HomeData.MIN_YEAR_SONGS - 1).forEach { log("s$it", now - it * 1000L) }
        start(HomeSection.YOUR_TOP_SONGS)

        assertEquals(View.GONE, section(HomeSection.YOUR_TOP_SONGS).visibility)
    }

    @Test
    fun flashbackShowsTheTopSongsOfThisWeekAYearAgo() {
        val week = HomeData.weekAgo(System.currentTimeMillis(), 1)
        repeat(4) { log("then", week.first + 3_600_000L + it) }
        log("also", week.first + 7_200_000L)
        start(HomeSection.FLASHBACK)

        val shown = section(HomeSection.FLASHBACK)
        assertEquals(View.VISIBLE, shown.visibility)
        val words = texts(shown)
        assertTrue(words.toString(), string(R.string.home_flashback_one_year) in words)
        assertTrue(words.toString(), "Song then" in words && "4 plays" in words && "Song also" in words)
        assertTrue(string(R.string.home_flashback_play) in words)
    }

    /** A year of [songs] different songs, with album [album] (titled after song "<prefix>1") played [albumPlays] times. */
    private fun year(year: Int, prefix: String, album: String, albumPlays: Int = 3, songs: Int = 20) {
        val from = HomeData.year(year).first + 1000L
        repeat(albumPlays) { log("${prefix}1", from + it, album = album) }
        (2..songs).forEach { log("$prefix$it", from + 100L + it) }
    }

    @Test
    fun bestOfOffersEachYearWithItsTopAlbum() {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        year(thisYear, "a", "big")
        year(thisYear - 1, "b", "older")
        start(HomeSection.BEST_OF)

        val shown = section(HomeSection.BEST_OF)
        assertEquals(View.VISIBLE, shown.visibility)
        val words = texts(shown)
        assertTrue(words.toString(), thisYear.toString() in words && (thisYear - 1).toString() in words)
        assertTrue(words.toString(), "Your most played album of $thisYear" in words && "Album a1" in words)
        assertTrue(words.toString(), "Artist, 3 plays" in words)
        assertTrue(words.toString(), "Play your top 20 of $thisYear" in words)

        find(shown) { it is TextView && it.text == (thisYear - 1).toString() }!!.performClick()
        assertTrue(texts(shown).toString(), "Album b1" in texts(shown))
    }

    @Test
    fun bestOfLeavesOutYearsWithTooFewPlays() {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        year(thisYear, "a", "big")
        year(thisYear - 1, "b", "few", songs = HomeData.MIN_YEAR_SONGS - 1)
        year(thisYear - 2, "c", "once", albumPlays = 1)
        start(HomeSection.BEST_OF)

        val words = texts(section(HomeSection.BEST_OF))
        assertTrue(words.toString(), thisYear.toString() in words)
        assertFalse(words.toString(), (thisYear - 1).toString() in words || (thisYear - 2).toString() in words)
    }

    @Test
    fun bestOfHidesUntilAYearHasEnough() {
        val now = System.currentTimeMillis()
        (1..5).forEach { log("s$it", now - it * 1000L) }
        start(HomeSection.BEST_OF)

        assertEquals(View.GONE, section(HomeSection.BEST_OF).visibility)
    }

    @Test
    fun theLikedSongsTileCountsEveryLikedSong() {
        val songs = (1..412).joinToString(",") { """{"id":"t$it","title":"T$it","starred":"2026-01-01T00:00:00Z"}""" }
        org.mockito.Mockito.`when`(AppTestEnv.subsonic.albumSongListClient.starred2)
            .thenAnswerOk("""{"status":"ok","starred2":{"song":[$songs]}}""")
        start(HomeSection.PLAYLISTS)

        val words = texts(section(HomeSection.PLAYLISTS))
        assertTrue(words.toString(), "412 songs" in words)
    }

    @Test
    fun historyIsASidewaysTimelineOfTheLastTwentySongs() {
        val now = System.currentTimeMillis()
        (1..25).forEach { log("s$it", now - (26 - it) * 3_600_000L) }
        start(HomeSection.HISTORY)

        val shown = section(HomeSection.HISTORY)
        assertEquals(View.VISIBLE, shown.visibility)
        val row = (find(shown) { it is android.widget.HorizontalScrollView } as ViewGroup).getChildAt(0) as ViewGroup
        assertEquals(20, row.childCount)
        val words = texts(shown)
        assertTrue(words.toString(), words.indexOf("Song s25") in 0 until words.indexOf("Song s24"))
        assertFalse(words.toString(), "Song s5" in words)
        val newest = row.getChildAt(0)
        assertTrue(newest.contentDescription.toString(), newest.contentDescription.startsWith("Song s25, Artist at "))
        assertTrue(newest.isClickable && newest.isLongClickable)
    }

    @Test
    fun theFirstSectionsShowAtOnceAndTheRestFollow() {
        start(HomeSection.SHARES)

        HomeLayout.set(listOf(HomeSection.SHARES, HomeSection.RADIO, HomeSection.BEST_OF, HomeSection.FLASHBACK, HomeSection.MOST_PLAYED, HomeSection.HISTORY))
        assertEquals(3, sections.childCount)

        page.settle()
        assertEquals(HomeLayout.current().map { it.id }, order())
    }

    private fun tallHome() {
        val now = System.currentTimeMillis()
        (1..6).forEach { log("s$it", now - it * 60_000L) }
        val albums = (1..8).joinToString(",") { """{"id":"al$it","name":"New $it","artist":"Band"}""" }
        org.mockito.Mockito.`when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
            .thenAnswerOk("""{"status":"ok","albumList2":{"album":[$albums]}}""")
        // Two sections with nothing to show come first, so the tall ones are built frames
        // after Home first lays out, as on a phone.
        start(HomeSection.SHARES, HomeSection.RADIO, HomeSection.HISTORY, HomeSection.RECENTLY_ADDED)
    }

    private val scroller get() = view<androidx.core.widget.NestedScrollView>(R.id.fragment_home_nested_scroll_view)

    @Test
    fun goingBackToHomeReturnsToWhereItWasScrolled() {
        tallHome()
        val room = scroller.getChildAt(0).height - scroller.height
        assertTrue("Home should be taller than the screen: $room", room > 120)
        scroller.scrollTo(0, room)

        view<View>(R.id.home_avatar).performClick()
        page.settle()
        assertEquals(R.id.settingsFragment, activity.navController.currentDestination?.id)
        activity.navController.popBackStack()
        page.settle()

        assertEquals(R.id.homeFragment, activity.navController.currentDestination?.id)
        assertEquals(room, scroller.scrollY)
    }

    @Test
    fun openingHomeFromTheDockStartsAtTheTop() {
        tallHome()
        scroller.scrollTo(0, 120)

        activity.navController.navigate(R.id.searchFragment)
        page.settle()
        activity.navController.navigate(R.id.homeFragment)
        page.settle()

        assertEquals(0, scroller.scrollY)
    }

    @Test
    fun aRebuiltHomeDrawsHistoryAtOnceWhileItRefreshes() {
        log("s1", System.currentTimeMillis() - 60_000L)
        start(HomeSection.HISTORY)
        assertEquals(View.VISIBLE, section(HomeSection.HISTORY).visibility)

        view<View>(R.id.home_avatar).performClick()
        page.settle()
        activity.navController.popBackStack()
        // Laid out, but the refresh thread not yet run: the kept plays already show.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertEquals(View.VISIBLE, section(HomeSection.HISTORY).visibility)
        assertTrue(texts(section(HomeSection.HISTORY)).toString(), "Song s1" in texts(section(HomeSection.HISTORY)))
    }

    @Test
    fun keptResultsAreRefreshedWhenTheyChange() {
        log("s1", System.currentTimeMillis() - 120_000L)
        start(HomeSection.HISTORY)

        log("s2", System.currentTimeMillis() - 60_000L)
        view<View>(R.id.home_avatar).performClick()
        page.settle()
        activity.navController.popBackStack()
        page.settle()

        val words = texts(section(HomeSection.HISTORY))
        assertTrue(words.toString(), words.indexOf("Song s2") in 0 until words.indexOf("Song s1"))
    }

    @Test
    fun recentlyAddedIsACarousel() {
        val albums = (1..14).joinToString(",") { """{"id":"al$it","name":"New $it","artist":"Band","created":"2026-11-0${(it % 9) + 1}T10:00:00Z"}""" }
        org.mockito.Mockito.`when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
            .thenAnswerOk("""{"status":"ok","albumList2":{"album":[$albums]}}""")
        start(HomeSection.RECENTLY_ADDED)

        val shown = section(HomeSection.RECENTLY_ADDED)
        val carousel = find(shown) { it is android.widget.HorizontalScrollView } as ViewGroup
        val row = carousel.getChildAt(0) as ViewGroup
        assertEquals(12, row.childCount)
        assertTrue(texts(shown).toString(), "New 1" in texts(shown) && "New 12" in texts(shown))
    }

    @Test
    fun recentlyAddedShowsAlbumAndArtistWithHowLongAgoOnTheCover() {
        val utc = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val today = utc.format(java.util.Date())
        val old = utc.format(java.util.Date(System.currentTimeMillis() - 60L * 24 * 3_600_000))
        org.mockito.Mockito.`when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
            .thenAnswerOk("""{"status":"ok","albumList2":{"album":[
                {"id":"n","name":"Neon Tides","artist":"Halcyon Drive","created":"$today"},
                {"id":"o","name":"Old Gold","artist":"Mira Vale","created":"$old"}]}}""")
        start(HomeSection.RECENTLY_ADDED)

        val shown = section(HomeSection.RECENTLY_ADDED)
        val words = texts(shown)
        assertTrue(words.toString(), "Neon Tides" in words && "Halcyon Drive" in words)
        assertTrue(words.toString(), "Old Gold" in words && "Mira Vale" in words)
        assertEquals("one badge, on the album added today", listOf("Today"), words.filter { it == "Today" || it.endsWith("ago") || it == "Last week" })
        val badge = find(shown) { it is TextView && it.text == "Today" }!!
        val cover = badge.parent as ViewGroup
        assertTrue("the badge sits on the cover", cover.childCount == 2)
        assertNotNull(find(shown) { it.contentDescription == "Neon Tides, Halcyon Drive, Today" })
    }

    @Test
    fun draggingARowMovesTheSectionAndHoldsTheSheetStill() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.RADIO)
        val sheet = openEdit()
        val list = sheet.view
        // Rows: header, presets, "On your Home", then the three sections.
        fun row(position: Int) = list.findViewHolderForAdapterPosition(position)!!

        sheet.dragCallback.onSelectedChanged(row(3), androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG)
        assertFalse("The sheet would slide away with the drag", sheet.sheetDraggable)
        assertTrue(sheet.dragCallback.onMove(list, row(3), row(4)))
        layout(sheet)
        assertTrue(sheet.dragCallback.onMove(list, row(4), row(5)))
        layout(sheet)
        sheet.dragCallback.clearView(list, row(5))
        page.settle()

        assertTrue(sheet.sheetDraggable)
        assertEquals(listOf(HomeSection.HISTORY, HomeSection.RADIO, HomeSection.LAST_PLAYED), HomeLayout.current())
        assertEquals(HomeLayout.current().map { it.id }, order())
    }

    @Test
    fun aRowCannotBeDraggedOutOfTheShownSections() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY)
        val sheet = openEdit()
        val list = sheet.view

        assertFalse(sheet.dragCallback.onMove(list, list.findViewHolderForAdapterPosition(3)!!, list.findViewHolderForAdapterPosition(2)!!))
        assertEquals(0, sheet.dragCallback.getMovementFlags(list, list.findViewHolderForAdapterPosition(1)!!))
        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.HISTORY), HomeLayout.current())
    }

    @Test
    fun aCountedPlayOfASongIsLoggedButRadioIsNot() {
        start()
        fun item(id: String, type: String) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setExtras(bundleOf("id" to id, "title" to "T", "albumId" to "al", "duration" to 99, "type" to type)).build()).build()

        MediaManager.logPlay(item("song", Constants.MEDIA_TYPE_MUSIC))
        MediaManager.logPlay(item("station", Constants.MEDIA_TYPE_RADIO))
        page.settle()

        val logged = AppTestEnv.db.playLogDao().between(Preferences.getServerId(), 0, Long.MAX_VALUE)
        assertEquals(listOf("song"), logged.map { it.songId })
        assertEquals(99, logged.single().duration)
        assertEquals("al", logged.single().albumId)
    }

    // Edit Home

    private fun openEdit(): EditHomeSheet {
        view<View>(R.id.home_edit_button).performClick()
        page.settle()
        val sheet = EditHomeSheet.latest!!
        layout(sheet)
        return sheet
    }

    /** Lays the sheet's list out tall enough to hold every row, after the dialog's own pass. */
    private fun layout(sheet: EditHomeSheet) {
        page.settle()
        val list = sheet.view
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(20000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 20000)
    }

    private fun tap(sheet: EditHomeSheet, description: String) {
        layout(sheet)
        val button = find(sheet.view) { it.contentDescription == description && it.isClickable } ?: error("No “$description” in ${texts(sheet.view)}")
        assertTrue("“$description” is disabled", button.isEnabled)
        button.performClick()
        layout(sheet)
    }

    private fun name(s: HomeSection) = string(s.title)

    @Test
    fun theSheetListsShownAndHiddenSections() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY)
        val sheet = openEdit()
        val words = texts(sheet.view)

        assertTrue(words.toString(), string(R.string.home_edit_title) in words && string(R.string.home_edit_on) in words)
        assertTrue(words.toString(), "2 showing" in words && "${HomeSection.values().size - 2} hidden" in words)
        assertTrue(words.toString(), string(R.string.home_desc_history) in words && string(R.string.home_desc_radio) in words)
        assertNotNull(find(sheet.view) { it.contentDescription == string(R.string.home_edit_add, name(HomeSection.RADIO)) })
        assertNull(find(sheet.view) { it.contentDescription == string(R.string.home_edit_add, name(HomeSection.HISTORY)) })
    }

    @Test
    fun hidingASectionTakesItOffHomeAtOnce() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.RADIO)
        val sheet = openEdit()

        tap(sheet, string(R.string.home_edit_hide, name(HomeSection.HISTORY)))

        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.RADIO), HomeLayout.current())
        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.RADIO).map { it.id }, order())
        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.RADIO), HomeLayout.fromStored(Preferences.getHomeSectorList()))
        assertNotNull(find(sheet.view) { it.contentDescription == string(R.string.home_edit_add, name(HomeSection.HISTORY)) })
    }

    @Test
    fun addingASectionPutsItAtTheEnd() {
        start(HomeSection.LAST_PLAYED)
        val sheet = openEdit()

        tap(sheet, string(R.string.home_edit_add, name(HomeSection.SHARES)))

        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.SHARES), HomeLayout.current())
        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.SHARES).map { it.id }, order())
    }

    @Test
    fun upAndDownMoveOneStepAndStopAtTheEnds() {
        start(HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.RADIO)
        val sheet = openEdit()

        tap(sheet, string(R.string.home_edit_move_down, name(HomeSection.LAST_PLAYED)))
        assertEquals(listOf(HomeSection.HISTORY, HomeSection.LAST_PLAYED, HomeSection.RADIO), HomeLayout.current())

        tap(sheet, string(R.string.home_edit_move_up, name(HomeSection.RADIO)))
        assertEquals(listOf(HomeSection.HISTORY, HomeSection.RADIO, HomeSection.LAST_PLAYED), HomeLayout.current())
        assertEquals(HomeLayout.current().map { it.id }, order())

        val top = find(sheet.view) { it.contentDescription == string(R.string.home_edit_move_up, name(HomeSection.HISTORY)) && it.isClickable }!!
        val bottom = find(sheet.view) { it.contentDescription == string(R.string.home_edit_move_down, name(HomeSection.LAST_PLAYED)) && it.isClickable }!!
        assertFalse(top.isEnabled)
        assertFalse(bottom.isEnabled)
    }

    @Test
    fun aPresetReplacesTheLayoutAndShowsAsSelected() {
        start(HomeSection.SHARES)
        val sheet = openEdit()

        val minimal = find(sheet.view) { it is TextView && it.text == string(R.string.home_preset_minimal) }!!
        minimal.performClick()
        layout(sheet)

        assertEquals(HomePreset.MINIMAL.sections, HomeLayout.current())
        assertEquals(HomePreset.MINIMAL.sections.map { it.id }, order())
        assertTrue(find(sheet.view) { it is TextView && it.text == string(R.string.home_preset_minimal) }!!.isSelected)
        assertFalse(find(sheet.view) { it is TextView && it.text == string(R.string.home_preset_balanced) }!!.isSelected)
    }

    @Test
    fun resetGoesBackToTheDefaultLayout() {
        start(HomeSection.SHARES)
        val sheet = openEdit()

        sheet.view.findViewById<View>(R.id.home_edit_reset).performClick()
        page.settle()

        assertEquals(HomeLayout.DEFAULTS, HomeLayout.current())
        assertEquals(HomeLayout.DEFAULTS.map { it.id }, order())
    }

    @Test
    fun everySectionOnSaysSo() {
        start(*HomeSection.values())
        val sheet = openEdit()

        assertTrue(string(R.string.home_edit_all_on) in texts(sheet.view))
    }

    @Test
    fun doneClosesTheSheet() {
        start()
        val sheet = openEdit()

        sheet.view.findViewById<View>(R.id.home_edit_done).performClick()
        page.settle()

        assertNull(EditHomeSheet.latest)
    }
}
