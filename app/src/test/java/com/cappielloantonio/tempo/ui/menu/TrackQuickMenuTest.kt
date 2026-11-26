package com.cappielloantonio.tempo.ui.menu

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.fragment.PlaylistPageFragment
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
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Long-press on a song: the lifted card, the quick actions, and the way on to the full sheet. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class TrackQuickMenuTest {
    private val page = SongPageTestSupport()
    private val mine = Playlist("p1", "Late Night Drive", 0, 3, null).apply { owner = "me" }

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(AppTestEnv.subsonic.playlistClient.playlists).thenAnswerOk(
            """{"status":"ok","playlists":{"playlist":[{"id":"p1","name":"Late Night Drive","owner":"me","songCount":3}]}}""",
        )
        `when`(AppTestEnv.subsonic.playlistClient.getPlaylist("p1")).thenAnswerOk(
            """{"status":"ok","playlist":{"id":"p1","name":"x","entry":[
            {"id":"s1","title":"Zebra Crossing","artist":"Mia","duration":200,"starred":"2026-01-01T00:00:00Z"},
            {"id":"s2","title":"Apple Blossom","artist":"Zed","album":"Orchard","albumId":"al2","duration":200},
            {"id":"s3","title":"Midnight","artist":"Arlo","duration":200}]}}""",
        )
        page.start()
        page.activity.navController.navigate(R.id.playlistPageFragment, bundleOf(Constants.PLAYLIST_OBJECT to mine, "is_offline" to false))
        page.settle()
    }

    @After
    fun tearDown() = page.stop()

    private val screen get() = page.current() as PlaylistPageFragment
    private fun tracks() = page.rows { it.filterIsInstance<SongRow.Track>().size == 3 }

    private fun longPress(title: String): TrackQuickMenu {
        screen.onTrackLongPress(page.track(tracks(), title), screen.requireView())
        page.settle()
        return menu()!!
    }

    private fun menu() = screen.childFragmentManager.findFragmentByTag("track_quick_menu") as TrackQuickMenu?

    private fun rows(menu: TrackQuickMenu): List<View> {
        val panel = menu.requireView().findViewById<ViewGroup>(R.id.quick_panel)
        return (0 until panel.childCount).map(panel::getChildAt).filter { it.findViewById<TextView>(R.id.quick_row_label) != null }
    }

    private fun labels(menu: TrackQuickMenu) = rows(menu).map { it.findViewById<TextView>(R.id.quick_row_label).text.toString() }
    private fun row(menu: TrackQuickMenu, label: String) = rows(menu).single { it.findViewById<TextView>(R.id.quick_row_label).text == label }

    private fun toast(): String? = page.activity.window.decorView.findViewWithTag<ViewGroup>("top_toast")
        ?.let { (it.getChildAt(1) as TextView).text.toString() }

    @Test
    fun aLongPressLiftsTheSongAndListsTheQuickActions() {
        val menu = longPress("Midnight")
        val view = menu.requireView()
        assertEquals("Midnight", view.findViewById<TextView>(R.id.quick_title).text.toString())
        assertEquals("Arlo · 3:20", view.findViewById<TextView>(R.id.quick_subtitle).text.toString())
        assertEquals(
            listOf("Play next", "Add to queue", "Add to playlist", "Like", "Download", "All Options…"),
            labels(menu),
        )
    }

    @Test
    fun aSongWithAnAlbumOffersGoToAlbum() {
        assertTrue(labels(longPress("Apple Blossom")).contains("Go to album"))
    }

    @Test
    fun goToAlbumIsLeftOutOnThatAlbumsOwnPage() {
        val song = Child("s9").apply { title = "Track"; albumId = "al1" }
        TrackQuickMenu.show(screen, bundleOf(Constants.TRACK_OBJECT to song, TrackMenus.ON_ALBUM to "al1"))
        page.settle()
        assertFalse(labels(menu()!!).contains("Go to album"))
    }

    @Test
    fun aLikedSongOffersUnlike() {
        assertTrue(labels(longPress("Zebra Crossing")).contains("Unlike"))
    }

    @Test
    fun allOptionsOpensTheFullSheetForTheSameSong() {
        val menu = longPress("Midnight")
        row(menu, "All Options…").performClick()
        page.settle()
        assertNull(menu())
        val entry = page.activity.navController.currentBackStackEntry!!
        assertEquals(R.id.songBottomSheetDialog, entry.destination.id)
        assertEquals("s3", entry.arguments!!.getParcelable<Child>(Constants.TRACK_OBJECT)!!.id)
        assertEquals("p1", entry.arguments!!.getString(Constants.PLAYLIST_ID))
    }

    @Test
    fun playNextConfirmsAndCloses() {
        row(longPress("Midnight"), "Play next").performClick()
        page.settle()
        assertEquals("Playing next", toast())
        assertNull(menu())
    }

    @Test
    fun likeStaysOpenAMomentToShowTheChangeThenCloses() {
        val menu = longPress("Midnight")
        row(menu, "Like").performClick()
        page.idle()
        assertEquals("Added to Liked Songs", toast())
        assertNotNull("still open", menu())
        assertTrue(labels(menu).contains("Unlike"))

        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(TrackQuickMenu.KEEP_OPEN_MS))
        page.settle()
        assertNull(menu())
    }

    @Test
    fun theToastGoesAfterTwoSeconds() {
        row(longPress("Midnight"), "Add to queue").performClick()
        page.idle()
        assertEquals("Added to end of queue", toast())
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(TopToast.SHOW_MS + 500))
        assertNull(toast())
    }

    @Test
    fun theRowsMenuButtonStillOpensTheFullSheet() {
        screen.onTrackMore(page.track(tracks(), "Midnight"), screen.requireView())
        page.settle()
        assertNull(menu())
        assertEquals(R.id.songBottomSheetDialog, page.activity.navController.currentDestination!!.id)
    }
}
