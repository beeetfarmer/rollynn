package com.cappielloantonio.tempo.ui.fragment

import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.os.bundleOf
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.model.DownloadPlaylistEntry
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import com.cappielloantonio.tempo.ui.menu.FloatingMenu
import com.cappielloantonio.tempo.ui.menu.OptionsSheet
import java.time.Duration
import java.util.Date

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class PlaylistPageFragmentTest {
    private val page = SongPageTestSupport()

    private val mine = Playlist("p1", "Late Night Drive", 0, 3, null).apply {
        owner = "me"
        comment = "Empty roads and city lights."
        changed = Date()
        duration = 600
    }
    private val theirs = Playlist("p2", "Riya's Mix", 0, 3, null).apply { owner = "riya" }

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(AppTestEnv.subsonic.playlistClient.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"p1","name":"Late Night Drive","owner":"me","songCount":3,"duration":600,"comment":"Empty roads and city lights."},
            {"id":"p2","name":"Riya's Mix","owner":"riya","songCount":3,"duration":600}]}}""")
        `when`(AppTestEnv.subsonic.playlistClient.getPlaylist("p1")).thenAnswerOk(songs("p1", ""))
            .thenAnswerOk(songs("p1", """,{"id":"r1","title":"Recommended One","artist":"Rec"}"""))
        `when`(AppTestEnv.subsonic.playlistClient.getPlaylist("p2")).thenAnswerOk(songs("p2", ""))
        `when`(AppTestEnv.subsonic.browsingClient.getSimilarSongs2(anyString(), any(Int::class.java) ?: 0))
            .thenAnswerOk("""{"status":"ok","similarSongs2":{"song":[
                {"id":"s1","title":"Zebra Crossing"},{"id":"r1","title":"Recommended One","artist":"Rec"},{"id":"r2","title":"Recommended Two"}]}}""")
        `when`(AppTestEnv.subsonic.playlistClient.updatePlaylist(anyString(), isNull(), any(), any(), any())).thenAnswerOk("""{"status":"ok"}""")
        page.start()
    }

    @After
    fun tearDown() = page.stop()

    private fun songs(id: String, extra: String) = """{"status":"ok","playlist":{"id":"$id","name":"x","entry":[
        {"id":"s1","title":"Zebra Crossing","artist":"Mia","duration":200,"starred":"2026-01-01T00:00:00Z","userRating":4},
        {"id":"s2","title":"Apple Blossom","artist":"Zed","duration":200},
        {"id":"s3","title":"Midnight","artist":"Arlo","duration":200}$extra]}}"""

    private fun open(playlist: Playlist = mine) {
        page.activity.navController.navigate(R.id.playlistPageFragment, bundleOf(Constants.PLAYLIST_OBJECT to playlist, "is_offline" to false))
        page.settle()
    }

    private val screen get() = page.current() as PlaylistPageFragment
    private fun tracks() = page.rows { it.filterIsInstance<SongRow.Track>().size == 3 }
    private fun <T : View> view(id: Int): T = page.view(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()

    /** Clicks [title] in the floating menu on screen, or else in the options sheet. */
    private fun clickMenu(title: String) {
        val floating = FloatingMenu.latest
        if (floating != null && title in floating.labels()) floating.click(title) else OptionsSheet.latest!!.click(title)
        page.settle()
    }

    private fun menuTitles() = OptionsSheet.latest!!.labels()

    private fun download(id: String, playlist: String, size: Long) {
        AppTestEnv.db.downloadDao().insert(Download(id).apply { downloadState = 1; title = id; this.size = size })
        AppTestEnv.db.downloadDao().insertPlaylistEntries(listOf(DownloadPlaylistEntry(id, playlist, "Late Night Drive", 0)))
    }

    @Test
    fun theHeroShowsCoverTitleOwnerDetailsAndDescription() {
        open()
        tracks()
        assertEquals("Late Night Drive", text(R.id.playlist_title))
        assertEquals("by You", text(R.id.playlist_owner))
        assertEquals("3 songs · 10 min · Updated today", text(R.id.playlist_meta))
        assertEquals("Empty roads and city lights.", text(R.id.playlist_description))
        assertTrue(view<View>(R.id.playlist_description).isShown)
        assertEquals("Cover of Late Night Drive", view<View>(R.id.playlist_cover).contentDescription)
    }

    @Test
    fun theDescriptionExpandsOnTap() {
        open()
        val description = view<TextView>(R.id.playlist_description)
        assertEquals(3, description.maxLines)
        description.performClick()
        assertEquals(Int.MAX_VALUE, description.maxLines)
    }

    @Test
    fun songsKeepThePlaylistsOrder() {
        open()
        assertEquals(listOf("Zebra Crossing", "Apple Blossom", "Midnight"), page.titles(tracks()).take(3))
        assertEquals("Mia", page.track(tracks(), "Zebra Crossing").subtitle)
    }

    @Test
    fun yourPlaylistOffersShareAndEditButNoPlusButton() {
        open()
        tracks()
        assertEquals("the + that only opened Search is gone", 0,
            page.current().requireView().resources.getIdentifier("playlist_add_songs", "id", page.activity.packageName))
        assertTrue(view<View>(R.id.playlist_share).isShown)
        assertEquals("Edit playlist", view<View>(R.id.playlist_edit).contentDescription)
    }

    @Test
    fun someoneElsesPlaylistOffersAddToLibraryInstead() {
        open(theirs)
        page.rows { it.filterIsInstance<SongRow.Track>().size == 3 }
        assertEquals("by riya", text(R.id.playlist_owner))
        assertEquals("Add to Library", view<View>(R.id.playlist_edit).contentDescription)
        assertFalse("no suggestions for someone else's playlist", page.songs.currentList.any { it is SongRow.Recommendation })

        view<View>(R.id.playlist_edit).performClick()
        page.settle()
        assertTrue(AppTestEnv.db.playlistDao().allSync.any { it.id == "p2" })
        page.rows { view<View>(R.id.playlist_edit).contentDescription == "Added to Library" }
        assertTrue(view<View>(R.id.playlist_edit).isActivated)
    }

    @Test
    fun recommendationsLeaveOutTheSongsAlreadyThere() {
        open()
        val rows = page.rows { r -> r.any { it is SongRow.Recommendation } }
        assertTrue(rows.any { it is SongRow.Section })
        assertEquals(listOf("+Recommended One", "+Recommended Two"), page.titles(rows).filter { it.startsWith("+") })
    }

    @Test
    fun addingARecommendationPutsItInThePlaylistAndUndoTakesItOut() {
        open()
        val rec = page.rows { r -> r.any { it is SongRow.Recommendation } }.filterIsInstance<SongRow.Recommendation>().first()
        screen.onAdd(rec)
        page.settle()
        verify(AppTestEnv.subsonic.playlistClient).updatePlaylist(eq("p1"), isNull(), isNull(), eq(arrayListOf("r1")), isNull())
        assertEquals("Added to Late Night Drive", page.snackbarText())
        assertTrue(page.rows { r -> r.any { it is SongRow.Recommendation && it.song.id == "r1" && it.added } }.isNotEmpty())

        page.rows { it.filterIsInstance<SongRow.Track>().size == 4 }
        page.snackbarAction()!!.performClick()
        page.settle()
        verify(AppTestEnv.subsonic.playlistClient).updatePlaylist("p1", null, null, null, arrayListOf(3))
        page.rows { r -> r.any { it is SongRow.Recommendation && it.song.id == "r1" && !it.added } }
    }

    @Test
    fun notDownloadedShowsTheDownloadButton() {
        open()
        tracks()
        assertEquals("Download playlist", view<View>(R.id.playlist_download).contentDescription)
        assertEquals("", text(R.id.playlist_download_status))
        assertFalse(view<View>(R.id.playlist_download).isActivated)
    }

    @Test
    fun aDownloadedPlaylistSaysSoAndBadgesItsSongs() {
        download("s1", "p1", 2_000_000)
        download("s2", "p1", 1_000_000)
        open()
        val rows = page.rows { r -> r.filterIsInstance<SongRow.Track>().count { it.downloaded } == 2 }
        assertFalse(page.track(rows, "Midnight").downloaded)
        assertEquals("Downloaded · 3.0 MB", text(R.id.playlist_download_status))
        assertEquals("Downloaded. Tap to remove the download", view<View>(R.id.playlist_download).contentDescription)
        assertTrue(view<View>(R.id.playlist_download).isActivated)

        view<View>(R.id.playlist_download).performClick()
        val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertTrue(dialog.isShowing)
    }

    @Test
    fun theMenuKeepsSyncAndSortButNotFind() {
        download("s1", "p1", 10)
        open()
        page.rows { r -> r.filterIsInstance<SongRow.Track>().any { it.downloaded } }
        view<View>(R.id.page_more).performClick()
        val titles = menuTitles()
        listOf("Sort songs…", "Sync downloads", "Pin").forEach { assertTrue("$it in $titles", it in titles) }
        assertFalse("the page has a search bar for that", "Find in playlist" in titles)
    }

    @Test
    fun findFiltersTheSongs() {
        open()
        tracks()
        val find = view<EditText>(R.id.playlist_find)
        assertTrue("there without opening anything", find.isShown)
        assertFalse("nothing to clear yet", view<View>(R.id.playlist_find_clear).isShown)

        find.requestFocus()
        find.append("mid")
        assertEquals(listOf("Midnight"), page.titles(page.rows { it.filterIsInstance<SongRow.Track>().size == 1 }))
        assertTrue(view<View>(R.id.playlist_find_clear).isShown)
        assertSame("the same view after the songs change", find, view<EditText>(R.id.playlist_find))
        assertTrue("still focused", find.isFocused)
        assertEquals("mid", find.text.toString())
        assertEquals("the cursor is where it was", 3, find.selectionStart)

        find.append("zzz")
        val none = page.rows { it.singleOrNull() is SongRow.Message }
        assertEquals(R.string.liked_no_matches, (none.single() as SongRow.Message).title)
        assertTrue(find.isFocused)

        view<View>(R.id.playlist_find_clear).performClick()
        assertEquals("", find.text.toString())
        assertTrue("the bar stays", find.isShown)
        assertFalse(view<View>(R.id.playlist_find_clear).isShown)
        tracks()
    }

    @Test
    fun theSearchBarSitsBelowPlayAndShuffle() {
        open()
        tracks()
        page.layOut()
        val bar = view<View>(R.id.playlist_find).parent as View
        assertTrue(bar.top >= (view<View>(R.id.page_play).parent as View).bottom)
    }

    @Test
    fun comingBackToAFilteredPlaylistStillShowsWhatFiltersIt() {
        open()
        tracks()
        view<EditText>(R.id.playlist_find).setText("mid")
        page.rows { it.filterIsInstance<SongRow.Track>().size == 1 }
        page.activity.navController.navigate(R.id.searchFragment)
        page.settle()

        page.activity.navController.popBackStack()
        page.settle()

        assertEquals("mid", view<EditText>(R.id.playlist_find).text.toString())
        assertEquals("typing carries on at the end", 3, view<EditText>(R.id.playlist_find).selectionStart)
        assertEquals(listOf("Midnight"), page.titles(page.rows { it.isNotEmpty() }))
        view<View>(R.id.playlist_find_clear).performClick()
        tracks()
    }

    private val keyboard get() = page.activity.getSystemService(InputMethodManager::class.java)

    private fun openKeyboard() {
        view<EditText>(R.id.playlist_find).requestFocus()
        keyboard.showSoftInput(view(R.id.playlist_find), 0)
        assertTrue(shadowOf(keyboard).isSoftInputVisible)
    }

    private fun drag(from: Float, to: Float) {
        fun touch(action: Int, y: Float) = MotionEvent.obtain(0, 0, action, page.recycler.width / 2f, y, 0).let {
            page.recycler.dispatchTouchEvent(it)
            it.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, from)
        touch(MotionEvent.ACTION_MOVE, (from + to) / 2)
        touch(MotionEvent.ACTION_MOVE, to)
        touch(MotionEvent.ACTION_CANCEL, to)
    }

    private fun barTop(): Int {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) // the scroll to the top
        page.settle()
        val place = Rect()
        page.recycler.offsetDescendantRectToMyCoords(view<View>(R.id.playlist_find_bar), place)
        return place.top
    }

    /** The phone of the review: the keyboard reaches up to about 550dp from the top. */
    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun tappingTheSearchBarBringsItToTheTopAndItStaysThere() {
        open()
        tracks()
        val density = page.activity.resources.displayMetrics.density
        val find = view<EditText>(R.id.playlist_find)
        assertTrue("where the keyboard would cover the songs", barTop() > 400 * density)

        find.requestFocus()
        val top = barTop()
        assertTrue("at the top, not $top", top in 0..(60 * density).toInt())

        find.append("mid")
        page.rows { it.filterIsInstance<SongRow.Track>().size == 1 }
        assertEquals("one result", top, barTop())
        find.append("zzz")
        page.rows { it.singleOrNull() is SongRow.Message }
        assertEquals("no results", top, barTop())
        assertTrue(find.isFocused)

        view<View>(R.id.playlist_find_clear).performClick()
        tracks()
        assertEquals("cleared, and still searching", top, barTop())

        drag(300 * density, 500 * density)
        page.settle()
        page.recycler.scrollToPosition(page.recycler.adapter!!.itemCount - 1)
        page.settle()
        assertEquals("no empty space left once done", page.recycler.height - page.recycler.paddingBottom,
            page.recycler.getChildAt(page.recycler.childCount - 1).bottom)

        page.recycler.scrollToPosition(0)
        page.settle()
        page.recycler.scrollBy(0, -10_000)
        assertTrue(barTop() > 400 * density)
        assertTrue("dragging leaves it focused", find.isFocused)
        find.performClick()
        assertEquals("tapped again", top, barTop())
    }

    @Test
    fun draggingTheSongsHidesTheKeyboardAndKeepsTheSearch() {
        open()
        tracks()
        page.layOut()
        openKeyboard()
        val find = view<EditText>(R.id.playlist_find)
        find.append("mid")
        page.rows { it.filterIsInstance<SongRow.Track>().size == 1 }
        assertTrue("typing leaves it open", shadowOf(keyboard).isSoftInputVisible)

        drag(1500f, 1100f)

        assertFalse(shadowOf(keyboard).isSoftInputVisible)
        assertEquals("mid", find.text.toString())
    }

    @Test
    fun leavingThePageHidesTheKeyboard() {
        open()
        tracks()
        openKeyboard()

        page.activity.navController.popBackStack()
        page.settle()

        assertFalse(shadowOf(keyboard).isSoftInputVisible)
    }

    @Test
    fun anEmptyPlaylistKeepsItsOwnMessageUnderTheSearchBar() {
        `when`(AppTestEnv.subsonic.playlistClient.getPlaylist("p2")).thenAnswerOk("""{"status":"ok","playlist":{"id":"p2","name":"x"}}""")
        open(theirs)
        fun message() = page.rows { it.singleOrNull() is SongRow.Message }.single() as SongRow.Message
        assertEquals(R.string.playlist_page_empty, message().title)
        assertTrue(view<View>(R.id.playlist_find).isShown)

        view<EditText>(R.id.playlist_find).setText("mid")
        page.settle()
        assertEquals("not \"no matches\"", R.string.playlist_page_empty, message().title)
    }

    @Test
    fun sortingKeepsEachSongsPlaceForItsMenu() {
        open()
        tracks()
        view<View>(R.id.page_more).performClick()
        clickMenu("Sort songs…")
        clickMenu(page.activity.getString(R.string.menu_sort_name))
        val sorted = page.rows { it.firstOrNull().let { r -> r is SongRow.Track && r.song.title == "Apple Blossom" } }
        assertEquals(listOf("Apple Blossom", "Midnight", "Zebra Crossing"), page.titles(sorted).take(3))

        screen.onTrackMore(page.track(sorted, "Apple Blossom"), view(R.id.page_more))
        page.settle()
        val entry = page.activity.navController.currentBackStackEntry!!
        assertEquals(R.id.songBottomSheetDialog, entry.destination.id)
        assertEquals("the server's place, not the shown one", 1, entry.arguments!!.getInt(Constants.ITEM_POSITION))
        assertEquals("p1", entry.arguments!!.getString(Constants.PLAYLIST_ID))
    }

    @Test
    fun theBackLinkNamesWhereItGoes() {
        page.activity.navController.navigate(R.id.playlistCatalogueFragment)
        page.settle()
        open()
        assertEquals("Playlists", text(R.id.page_back))

        val folder = AppTestEnv.db.playlistFolderDao().insertFolder(PlaylistFolder(name = "Road Trips"))
        AppTestEnv.db.playlistFolderDao().assignPlaylist(PlaylistFolderEntry("p1", folder, 0))
        // The folder screen leaves at once for a folder the library hasn't loaded yet.
        val library = androidx.lifecycle.ViewModelProvider(page.activity)[com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel::class.java]
        page.rows { library.library.value?.folder(folder) != null }
        page.activity.navController.navigate(R.id.playlistFolderFragment, bundleOf(Constants.PLAYLIST_FOLDER_ID to folder))
        page.settle()
        assertTrue(page.current() is PlaylistFolderFragment)
        open()
        page.rows { text(R.id.page_back) == "Road Trips" }
    }

    @Test
    fun deletingFromTheMenuLeavesThePage() {
        page.activity.navController.navigate(R.id.playlistCatalogueFragment)
        page.settle()
        open()
        tracks()
        view<View>(R.id.page_more).performClick()
        clickMenu("Delete")
        val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        page.settle()
        assertTrue(page.current() is PlaylistCatalogueFragment)
    }

    @Test
    fun offlineHidesWhatNeedsTheServer() {
        download("s1", "p1", 10)
        NetworkUtil.setServerReachable(false)
        open()
        val rows = page.rows { it.filterIsInstance<SongRow.Track>().isNotEmpty() }
        assertEquals(listOf("s1"), rows.filterIsInstance<SongRow.Track>().map { it.song.id })
        assertFalse(view<View>(R.id.playlist_share).isShown)
        assertFalse(rows.any { it is SongRow.Recommendation })
    }

    @Test
    fun theNowPlayingSongIsHighlighted() {
        open()
        tracks()
        androidx.lifecycle.ViewModelProvider(page.activity)[com.cappielloantonio.tempo.viewmodel.PlaybackViewModel::class.java]
            .update("s2", false)
        page.settle()
        page.layOut()
        val position = page.songs.currentList.indexOfFirst { (it as? SongRow.Track)?.song?.id == "s2" }
        val row = page.recycler.findViewHolderForAdapterPosition(position + 1)!!.itemView
        assertTrue(row.findViewById<View>(R.id.song_equalizer).isShown)
        assertEquals("Apple Blossom, Zed, now playing", row.contentDescription)
    }

    // Rows

    private fun rowView(id: String): View {
        page.layOut()
        val position = page.songs.currentList.indexOfFirst { (it as? SongRow.Track)?.song?.id == id }
        return page.recycler.findViewHolderForAdapterPosition(position + 1)!!.itemView
    }

    @Test
    fun rowsShowTheHeartAndStarRating() {
        open()
        tracks()
        val liked = rowView("s1")
        assertTrue(liked.findViewById<View>(R.id.song_liked).isShown)
        assertEquals("★★★★☆", liked.findViewById<TextView>(R.id.song_rating).text.toString())
        assertTrue(liked.contentDescription.contains("liked"))
        assertTrue(liked.contentDescription.contains("rated 4 stars"))
        assertFalse("nothing to show for an unrated song", rowView("s2").findViewById<View>(R.id.song_marks).isShown)
    }

    @Test
    fun likingOrRatingFromTheSongMenuUpdatesTheRow() {
        open()
        tracks()
        com.cappielloantonio.tempo.service.MediaManager.postFavoriteEvent("s2", Date())
        com.cappielloantonio.tempo.service.MediaManager.postRatingEvent("s2", 2)
        page.settle()
        val row = rowView("s2")
        assertTrue(row.findViewById<View>(R.id.song_liked).isShown)
        assertEquals("★★☆☆☆", row.findViewById<TextView>(R.id.song_rating).text.toString())
    }

    @Test
    fun longTitlesWrapToASecondLine() {
        open()
        tracks()
        assertEquals(2, rowView("s1").findViewById<TextView>(R.id.song_title).maxLines)
    }

    @Test
    fun songsDownloadingShowTheirProgress() {
        open()
        tracks()
        page.songs.setDownloadProgress(mapOf("s2" to 0.4f))
        page.settle()
        val ring = rowView("s2").findViewById<com.google.android.material.progressindicator.CircularProgressIndicator>(R.id.song_download_progress)
        assertTrue(ring.isShown)
        assertEquals(40, ring.progress)
        assertFalse(rowView("s1").findViewById<View>(R.id.song_download_progress).isShown)

        page.songs.setDownloadProgress(emptyMap())
        page.settle()
        assertFalse(rowView("s2").findViewById<View>(R.id.song_download_progress).isShown)
    }

    // The page

    @Test
    fun theCoverTakesMostOfTheWidth() {
        open()
        val cover = view<View>(R.id.playlist_cover)
        val metrics = page.activity.resources.displayMetrics
        assertEquals(minOf((metrics.widthPixels * 0.62f).toInt(), (300 * metrics.density).toInt()), cover.layoutParams.width)
        assertEquals(cover.layoutParams.width, cover.layoutParams.height)
    }

    @Test
    fun theStatusBarStaysSeeThroughUnderASongsMenu() {
        open()
        tracks()
        assertEquals(android.graphics.Color.TRANSPARENT, page.activity.window.statusBarColor)
        screen.onTrackMore(page.track(tracks(), "Midnight"), view(R.id.page_more))
        page.settle()
        assertEquals(R.id.songBottomSheetDialog, page.activity.navController.currentDestination!!.id)
        assertEquals(android.graphics.Color.TRANSPARENT, page.activity.window.statusBarColor)

        page.activity.navController.popBackStack()
        page.settle()
        assertTrue(page.current() is PlaylistPageFragment)
        assertEquals(android.graphics.Color.TRANSPARENT, page.activity.window.statusBarColor)
    }

    @Test
    fun leavingForAnOrdinaryPageStillRestoresTheStatusBar() {
        open()
        tracks()
        page.activity.navController.navigate(R.id.searchFragment)
        page.settle()
        assertTrue(page.activity.window.statusBarColor != android.graphics.Color.TRANSPARENT)
    }

    @Test
    fun aRefusedAddPutsTheToggleBack() {
        `when`(AppTestEnv.subsonic.playlistClient.updatePlaylist(anyString(), isNull(), any(), any(), any()))
            .thenAnswerOk("""{"status":"failed","error":{"code":50,"message":"not allowed"}}""")
        open()
        val rec = page.rows { r -> r.any { it is SongRow.Recommendation } }.filterIsInstance<SongRow.Recommendation>().first()
        screen.onAdd(rec)
        page.settle()
        page.rows { r -> r.any { it is SongRow.Recommendation && it.song.id == rec.song.id && !it.added } }
        assertEquals("the server's reason", "Couldn’t add the song: not allowed", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun editOpensTheEditPage() {
        open()
        tracks()
        view<View>(R.id.playlist_edit).performClick()
        page.settle()
        assertTrue(page.current() is PlaylistEditFragment)
    }

    @Test
    fun aReadOnlyPlaylistOffersNoSuggestions() {
        `when`(AppTestEnv.subsonic.playlistClient.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"p1","name":"Late Night Drive","owner":"me","readonly":true}]}}""")
        open()
        tracks()
        page.settle()
        val rows = page.rows { r -> r.none { it is SongRow.Recommendation } }
        assertFalse(rows.any { it is SongRow.Section })
    }
}
