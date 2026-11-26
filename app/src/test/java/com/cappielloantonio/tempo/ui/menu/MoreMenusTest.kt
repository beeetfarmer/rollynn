package com.cappielloantonio.tempo.ui.menu

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.fragment.AlbumPageFragment
import com.cappielloantonio.tempo.ui.fragment.LibraryFragment
import com.cappielloantonio.tempo.ui.fragment.PlaylistCatalogueFragment
import com.cappielloantonio.tempo.ui.fragment.SongPageTestSupport
import com.cappielloantonio.tempo.ui.fragment.bottomsheetdialog.AlbumBottomSheetDialog
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog

/** The dock's More, the library filter, the album page's ⋯, and the playlist menus, in the new menu styles. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class MoreMenusTest {
    private val page = SongPageTestSupport()
    private val client get() = AppTestEnv.subsonic.playlistClient

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(client.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"p1","name":"Late Night Drive","owner":"me","songCount":3},
            {"id":"p2","name":"Riya's Mix","owner":"riya","songCount":5}]}}""")
        `when`(client.getPlaylist(any())).thenAnswerOk("""{"status":"ok","playlist":{"id":"p1","name":"x","entry":[]}}""")
        page.start()
    }

    @After
    fun tearDown() {
        FloatingMenu.latest?.dismiss()
        OptionsSheet.latest?.dismiss()
        Preferences.setActiveMusicFolderId(null)
        page.stop()
    }

    private fun go(destination: Int, args: android.os.Bundle? = null) {
        page.activity.navController.navigate(destination, args)
        page.settle()
    }

    private fun destination() = page.activity.navController.currentDestination!!.id

    private fun find(root: View, match: (View) -> Boolean): View? {
        if (match(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), match)?.let { return it }
        return null
    }

    // The dock's More

    private fun moreButton(): View = find(page.activity.window.decorView) {
        it.id == R.id.dock_item_label && (it as TextView).text == "More"
    }!!.parent as View

    @Test
    fun moreListsTheSectionsNotInTheDock() {
        moreButton().performClick()
        val menu = FloatingMenu.latest!!
        assertEquals(listOf("Library", "Albums", "Artists", "Downloads", "Settings"), menu.labels().filter { it != "Rewind" })
        assertFalse("the dock's own sections stay out", menu.labels().contains("Home"))
        assertTrue(menu.checked().isEmpty())
    }

    @Test
    fun pickingASectionGoesThereAndTicksItNextTime() {
        moreButton().performClick()
        FloatingMenu.latest!!.click("Settings")
        page.settle()
        assertEquals(R.id.settingsFragment, destination())
        assertNull("the menu closes", FloatingMenu.latest)

        moreButton().performClick()
        assertEquals(listOf("Settings"), FloatingMenu.latest!!.checked())
    }

    // The library filter on Home

    @Test
    fun theLibraryFilterTicksTheActiveLibraryAndAsksToRestart() {
        `when`(AppTestEnv.subsonic.browsingClient.musicFolders).thenAnswerOk(
            """{"status":"ok","musicFolders":{"musicFolder":[{"id":"1","name":"Music"},{"id":"2","name":"Audiobooks"}]}}""",
        )
        go(R.id.homeFragment)
        page.current().requireView().findViewById<View>(R.id.home_library_filter).performClick()
        page.settle()

        val menu = FloatingMenu.latest!!
        assertEquals(listOf("All libraries", "Music", "Audiobooks"), menu.labels())
        assertEquals(listOf("All libraries"), menu.checked())

        menu.click("Audiobooks")
        page.settle()
        assertEquals("2", Preferences.getActiveMusicFolderId())
        assertTrue(ShadowDialog.getLatestDialog().isShowing)
    }

    // The album page's ⋯

    @Test
    fun theAlbumPagesMenuOpensTheAlbumSheetWithRate() {
        val album = AlbumID3("al1").apply { name = "Night Swim"; artist = "Juno"; artistId = "ar1" }
        go(R.id.albumPageFragment, bundleOf(Constants.ALBUM_OBJECT to album))
        (page.current() as AlbumPageFragment).onOptionsItemSelected(RoboMenuItem(R.id.action_album_options))
        page.settle()

        assertEquals(R.id.albumBottomSheetDialog, destination())
        val host = page.activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val sheet = host.childFragmentManager.fragments.filterIsInstance<AlbumBottomSheetDialog>().single()
        val rate = sheet.requireView().findViewById<TextView>(R.id.rate_text_view)
        assertEquals("Rate album", rate.text.toString())
        assertTrue(rate.isShown)
    }

    // A playlist's ⋯ on Library

    @Test
    fun aPlaylistsMenuOnLibraryOpensTheSheetAndEditOpensTheEditPage() {
        go(R.id.libraryFragment)
        val playlist = Playlist("p1", "Late Night Drive", 0, 3, null).apply { owner = "me" }
        (page.current() as LibraryFragment).onPlaylistLongClick(bundleOf(Constants.PLAYLIST_OBJECT to playlist))
        page.settle()

        val sheet = OptionsSheet.latest!!
        assertTrue(sheet.labels().containsAll(listOf("Play Next", "Add to Queue", "Edit", "Delete")))
        sheet.click("Edit")
        page.settle()
        assertEquals(R.id.playlistEditFragment, destination())
    }

    @Test
    fun someoneElsesPlaylistCantBeEditedFromLibrary() {
        go(R.id.libraryFragment)
        val playlist = Playlist("p2", "Riya's Mix", 0, 5, null).apply { owner = "riya" }
        (page.current() as LibraryFragment).onPlaylistLongClick(bundleOf(Constants.PLAYLIST_OBJECT to playlist))
        page.settle()
        val labels = OptionsSheet.latest!!.labels()
        assertFalse(labels.contains("Edit"))
        assertFalse(labels.contains("Delete"))
        assertTrue(labels.contains("Play Next"))
    }

    // The Playlists tab's + and sort

    @Test
    fun thePlusButtonOffersNewPlaylistAndNewFolder() {
        go(R.id.playlistCatalogueFragment)
        page.current().requireView().findViewById<View>(R.id.playlists_new_button).performClick()
        assertEquals(listOf("New Playlist", "New Folder"), FloatingMenu.latest!!.labels())
    }

    @Test
    fun aNewPlaylistIsMadeThenOpensOnTheEditPage() {
        `when`(client.createPlaylist(any(), any(), any())).thenAnswerOk("""{"status":"ok"}""")
        go(R.id.playlistCatalogueFragment)
        `when`(client.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"n1","name":"New Playlist","owner":"me","created":"2026-11-26T10:00:00Z"}]}}""")
        page.current().requireView().findViewById<View>(R.id.playlists_new_button).performClick()
        FloatingMenu.latest!!.click("New Playlist")
        page.settle()

        verify(client).createPlaylist(null, "New Playlist", arrayListOf())
        assertEquals(R.id.playlistEditFragment, destination())
        val entry = page.activity.navController.currentBackStackEntry!!
        assertEquals("n1", entry.arguments!!.getParcelable<Playlist>(Constants.PLAYLIST_OBJECT)!!.id)
    }

    @Test
    fun aRefusedNewPlaylistSaysWhy() {
        `when`(client.createPlaylist(any(), any(), any()))
            .thenAnswerOk("""{"status":"failed","error":{"code":50,"message":"not allowed"}}""")
        go(R.id.playlistCatalogueFragment)
        page.current().requireView().findViewById<View>(R.id.playlists_new_button).performClick()
        FloatingMenu.latest!!.click("New Playlist")
        page.settle()

        assertTrue(page.current() is PlaylistCatalogueFragment)
        val toast = page.activity.window.decorView.findViewWithTag<ViewGroup>("top_toast")
        assertEquals("not allowed", (toast.getChildAt(1) as TextView).text.toString())
    }

    @Test
    fun theSortMenuTicksTheCurrentSort() {
        go(R.id.playlistCatalogueFragment)
        val tab = page.current() as PlaylistCatalogueFragment
        tab.onSort(tab.requireView())
        val menu = FloatingMenu.latest!!
        assertEquals(1, menu.checked().size)
        val other = menu.labels().first { it !in menu.checked() }
        menu.click(other)
        page.settle()

        tab.onSort(tab.requireView())
        assertEquals(listOf(other), FloatingMenu.latest!!.checked())
    }

    // The sheet itself

    @Test
    fun theSheetShowsItsHeaderTilesAndCardsWithDeleteInRed() {
        var tapped = ""
        OptionsSheet(page.activity)
            .header("Road Trips", "Folder · 3 playlists", folderCovers = listOf("a", "b"))
            .tile(R.string.playlist_pin, R.drawable.ic_menu_star) { tapped = "pin" }
            .row(R.string.playlist_folder_rename, R.drawable.ic_menu_edit) { tapped = "rename" }
            .group()
            .row(R.string.playlist_folder_delete, R.drawable.ic_menu_trash, danger = true) { tapped = "delete" }
            .show()
        page.idle()
        val header = OptionsSheet.latest!!.view()!!
        val root = header.rootView
        assertEquals("Road Trips", root.findViewById<TextView>(R.id.options_title).text.toString())
        assertTrue("a folder shows its mosaic", root.findViewById<View>(R.id.options_folder).isShown)
        assertFalse(root.findViewById<View>(R.id.options_cover).isShown)
        assertEquals(1, root.findViewById<ViewGroup>(R.id.options_tiles).childCount)
        val body = root.findViewById<ViewGroup>(R.id.options_body)
        assertEquals("tiles, then two cards", 3, body.childCount)

        val delete = find(root) { it is TextView && it.text == "Delete" } as TextView
        val error = com.cappielloantonio.tempo.util.UIUtil.getThemeColor(page.activity, androidx.appcompat.R.attr.colorError)
        assertEquals(error, delete.currentTextColor)
        delete.performClick()
        page.idle()
        assertEquals("delete", tapped)
        assertNull("tapping closes it", OptionsSheet.latest)
    }
}
