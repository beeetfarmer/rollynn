package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistSort
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class PlaylistCatalogueFragmentTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private val folders get() = AppTestEnv.db.playlistFolderDao()
    private var roadTrips = 0L
    private var monsoon = 0L

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        AppTestEnv.setPreference("user", "me")
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(AppTestEnv.subsonic.playlistClient.playlists).thenAnswerOk(PLAYLISTS)
        `when`(AppTestEnv.subsonic.albumSongListClient.starred2)
            .thenAnswerOk("""{"status":"ok","starred2":{"song":[{"id":"s1"},{"id":"s2"},{"id":"s3"}]}}""")
        // Road Trips holds Monsoon and Alpha; Monsoon holds Bravo; Charlie and Delta are at the top, Delta pinned.
        roadTrips = folders.insertFolder(PlaylistFolder(name = "Road Trips"))
        monsoon = folders.insertFolder(PlaylistFolder(name = "Monsoon", parentId = roadTrips))
        folders.assignPlaylist(PlaylistFolderEntry("a", roadTrips, 0))
        folders.assignPlaylist(PlaylistFolderEntry("b", monsoon, 0))
        AppTestEnv.db.playlistDao().insert(Playlist("d", "Delta", 0, 2, null))

        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
        openTab()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun openTab() {
        activity.navController.navigate(R.id.playlistCatalogueFragment)
        settle()
    }

    private fun settle() {
        idle()
        AppTestEnv.settle()
        idle()
    }

    private fun current(): Fragment {
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return host.childFragmentManager.primaryNavigationFragment!!
    }

    private val tab get() = current() as PlaylistCatalogueFragment
    private val folderScreen get() = current() as PlaylistFolderFragment
    private fun <T : View> view(id: Int): T = current().requireView().findViewById(id)
    private fun adapter(id: Int) = view<RecyclerView>(id).adapter as PlaylistLibraryAdapter

    /** The list diffs on a background thread, so its rows land a moment after the data. */
    private fun rows(id: Int = R.id.playlists_recycler, check: (List<LibraryRow>) -> Boolean): List<LibraryRow> {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            AppTestEnv.settle()
            idle()
            val list = adapter(id).currentList
            if (check(list)) return list
            if (System.currentTimeMillis() > deadline) throw AssertionError("the list is $list")
            Thread.sleep(5)
        }
    }

    private fun names(rows: List<LibraryRow>) = rows.mapNotNull {
        when (it) {
            is LibraryRow.Folder -> "[${it.folder.name}]"
            is LibraryRow.Item -> it.playlist.name
            else -> null
        }
    }

    private fun item(rows: List<LibraryRow>, name: String) = rows.filterIsInstance<LibraryRow.Item>().single { it.playlist.name == name }

    // The tab

    @Test
    fun allShowsTheTilesThenTopLevelFoldersThenTopLevelPlaylistsWithPinsFirst() {
        val list = rows { names(it).isNotEmpty() }

        assertTrue(list[0] is LibraryRow.Tiles)
        assertTrue(list[1] is LibraryRow.Controls)
        assertEquals(LibraryRow.Header(R.string.playlist_section_folders), list[2])
        assertEquals(listOf("[Road Trips]", "Delta", "Charlie"), names(list))
        assertTrue(item(list, "Delta").pinned)
        assertEquals("by riya", PlaylistLibraryAdapter.owner(activity, item(list, "Charlie")))
    }

    @Test
    fun theLikedSongsTileShowsTheServersCount() {
        val tiles = rows { (it.firstOrNull() as? LibraryRow.Tiles)?.likedCount != null }[0] as LibraryRow.Tiles
        assertEquals(3, tiles.likedCount)
    }

    @Test
    fun aFolderRowCountsThePlaylistsInItsSubFoldersToo() {
        val folder = rows { names(it).isNotEmpty() }.filterIsInstance<LibraryRow.Folder>().single()
        assertEquals(2, folder.playlistCount)
    }

    @Test
    fun theFilterPillsSwitchWhatShows() {
        rows { names(it).isNotEmpty() }

        view<View>(R.id.playlists_filter_folders).performClick()
        assertEquals(listOf("[Road Trips]"), names(rows { names(it) == listOf("[Road Trips]") }))
        assertFalse("tiles only under All", adapter(R.id.playlists_recycler).currentList.any { it is LibraryRow.Tiles })

        view<View>(R.id.playlists_filter_playlists).performClick()
        assertEquals(listOf("Delta", "Alpha", "Bravo", "Charlie"), names(rows { names(it).size == 4 }))
        val pills = view<com.google.android.material.chip.ChipGroup>(R.id.playlists_filters)
        assertEquals(listOf("All", "Folders", "Playlists", "Downloaded"),
            (0 until pills.childCount).map { (pills.getChildAt(it) as TextView).text.toString() })
    }

    @Test
    fun theDownloadsTileShowsDownloadedPlaylistsAndSaysWhenThereAreNone() {
        rows { names(it).isNotEmpty() }

        tab.onDownloads()

        val list = rows { it.any { row -> row is LibraryRow.Empty } }
        assertEquals(LibraryRow.Empty(R.string.playlist_empty_downloaded), list.last())
        assertEquals(R.id.playlists_filter_downloaded, view<com.google.android.material.chip.ChipGroup>(R.id.playlists_filters).checkedChipId)
    }

    @Test
    fun searchingFindsPlaylistsAndFoldersInsideFolders() {
        rows { names(it).isNotEmpty() }
        view<View>(R.id.playlists_search_button).performClick()
        assertEquals(View.VISIBLE, view<View>(R.id.playlists_search_field).visibility)

        view<EditText>(R.id.playlists_search_input).setText("o")

        assertEquals(listOf("[Monsoon]", "[Road Trips]", "Bravo"), names(rows { names(it).size == 3 }))
        view<View>(R.id.playlists_search_close).performClick()
        assertEquals(View.GONE, view<View>(R.id.playlists_search_field).visibility)
        rows { names(it) == listOf("[Road Trips]", "Delta", "Charlie") }
    }

    @Test
    fun theGridLayoutAndSortAreRememberedForNextTime() {
        rows { names(it).isNotEmpty() }

        tab.onLayout(true)
        val sort = PlaylistSort.NAME
        val viewModel = androidx.lifecycle.ViewModelProvider(activity)[com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel::class.java]
        viewModel.setSort(sort)

        assertTrue(Preferences.isPlaylistsGrid())
        assertEquals("NAME", Preferences.getPlaylistsSort())
        val list = rows { it.none { row -> row is LibraryRow.Header } && (it[1] as LibraryRow.Controls).grid }
        assertTrue("folders and playlists are cells", adapter(R.id.playlists_recycler).isCell(list.indexOfFirst { it is LibraryRow.Folder }))
        assertFalse("tiles span the width", adapter(R.id.playlists_recycler).isCell(0))
        assertEquals(LibraryRow.Controls(PlaylistSort.NAME, true), list[1])
    }

    @Test
    fun offlineOnlyFoldersWithDownloadsShowAndNothingIsDeleted() {
        rows { names(it).isNotEmpty() }
        NetworkUtil.setServerReachable(false)
        androidx.lifecycle.ViewModelProvider(activity)[com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel::class.java].refresh()

        val list = rows { names(it).isEmpty() }

        assertTrue(list.last() is LibraryRow.Empty)
        assertEquals(2, folders.getAllFoldersSync().size)
        assertEquals(2, folders.getAllEntriesSync().size)
    }

    // Menus

    private fun menuTitles(): List<String> = com.cappielloantonio.tempo.ui.menu.OptionsSheet.latest!!.labels()

    private fun clickMenu(title: String) {
        com.cappielloantonio.tempo.ui.menu.OptionsSheet.latest!!.click(title)
        idle()
    }

    @Test
    fun onlyYourOwnPlaylistsCanBeEditedOrDeleted() {
        val list = rows { names(it).isNotEmpty() }
        val anchor = view<View>(R.id.playlists_recycler)

        tab.onPlaylistMore(item(list, "Charlie"), anchor)
        assertEquals(listOf("Download all", "Pin", "Share", "Play Next", "Add to Queue", "Move to Folder…"), menuTitles())

        tab.onPlaylistMore(item(list, "Delta"), anchor)
        assertTrue(menuTitles().containsAll(listOf("Unpin", "Edit", "Delete")))
    }

    @Test
    fun pinAndUnpinShowAPinNotAStar() {
        val list = rows { names(it).isNotEmpty() }
        val anchor = view<View>(R.id.playlists_recycler)
        val sheet = { com.cappielloantonio.tempo.ui.menu.OptionsSheet.latest!! }

        tab.onPlaylistMore(item(list, "Charlie"), anchor)
        assertEquals(R.drawable.ic_menu_pin, sheet().icon("Pin"))
        sheet().dismiss()

        tab.onPlaylistMore(item(list, "Delta"), anchor)
        assertEquals("a pinned playlist offers a struck-out pin", R.drawable.ic_menu_unpin, sheet().icon("Unpin"))
        sheet().dismiss()

        tab.onFolderMore(list.filterIsInstance<LibraryRow.Folder>().single(), anchor)
        assertEquals(R.drawable.ic_menu_pin, sheet().icon("Pin"))
    }

    @Test
    fun pinningFromTheMenuCanBeUndone() {
        val list = rows { names(it).isNotEmpty() }
        tab.onPlaylistMore(item(list, "Charlie"), view(R.id.playlists_recycler))

        clickMenu("Pin")
        settle()
        assertTrue(AppTestEnv.db.playlistDao().allSync.any { it.id == "c" })
        assertEquals("both pinned, by name", listOf("Charlie", "Delta"), names(rows { item(it, "Charlie").pinned }).drop(1))

        val snackbar = activity.findViewById<View>(com.google.android.material.R.id.snackbar_action)
        snackbar.performClick()
        settle()
        assertFalse(AppTestEnv.db.playlistDao().allSync.any { it.id == "c" })
    }

    @Test
    fun deletingAFolderButKeepingItsPlaylistsMovesThemUpAndCanBeUndone() {
        val folder = rows { names(it).isNotEmpty() }.filterIsInstance<LibraryRow.Folder>().single()
        tab.onFolderMore(folder, view(R.id.playlists_recycler))
        clickMenu("Delete")

        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertEquals(2, dialog.listView.adapter.count)
        shadowOf(dialog.listView).performItemClick(0)
        settle()

        assertNull(folders.getFolderById(roadTrips))
        assertNull(folders.getFolderById(monsoon)!!.parentId)
        assertNull(folders.getEntryForPlaylist("a"))
        assertEquals(listOf("[Monsoon]", "Delta", "Alpha", "Charlie"), names(rows { names(it).size == 4 }))

        activity.findViewById<View>(com.google.android.material.R.id.snackbar_action).performClick()
        settle()
        assertEquals(roadTrips, folders.getFolderById(monsoon)!!.parentId)
        assertEquals(roadTrips, folders.getEntryForPlaylist("a")!!.folderId)
    }

    // The folder screen

    private fun openRoadTrips() {
        rows { names(it).isNotEmpty() }
        tab.onFolder(rows { true }.filterIsInstance<LibraryRow.Folder>().single())
        settle()
    }

    @Test
    fun aFolderOpensItsOwnScreenWithSubFoldersFirst() {
        openRoadTrips()

        assertEquals("Road Trips", view<TextView>(R.id.folder_title).text.toString())
        assertEquals("Playlists", view<TextView>(R.id.folder_back).text.toString())
        val list = rows(R.id.folder_recycler) { names(it).size == 2 }
        assertEquals(listOf("[Monsoon]", "Alpha"), names(list))
        assertEquals(LibraryRow.AddPlaylists, list.last())
    }

    @Test
    fun aSubFolderNamesItsParentInTheBackLink() {
        openRoadTrips()
        folderScreen.onFolder(rows(R.id.folder_recycler) { names(it).size == 2 }.filterIsInstance<LibraryRow.Folder>().single())
        settle()

        assertEquals("Monsoon", view<TextView>(R.id.folder_title).text.toString())
        assertEquals("Road Trips", view<TextView>(R.id.folder_back).text.toString())
        assertEquals(listOf("Bravo"), names(rows(R.id.folder_recycler) { names(it).size == 1 }))

        activity.onBackPressedDispatcher.onBackPressed()
        settle()
        assertEquals("Road Trips", view<TextView>(R.id.folder_title).text.toString())
    }

    @Test
    fun removingInEditModeMovesItemsUpALevelWithoutDeletingThem() {
        openRoadTrips()
        view<View>(R.id.folder_edit).performClick()
        idle()
        assertEquals("Done", view<TextView>(R.id.folder_edit).text.toString())
        val list = rows(R.id.folder_recycler) { it.none { row -> row is LibraryRow.AddPlaylists } }

        folderScreen.onRemove(item(list, "Alpha"))
        folderScreen.onRemove(list.filterIsInstance<LibraryRow.Folder>().single())
        settle()

        assertNull("Alpha is back at the top level", folders.getEntryForPlaylist("a"))
        assertNull(folders.getFolderById(monsoon)!!.parentId)
        assertEquals(PlaylistFolderEntry("b", monsoon, 0), folders.getEntryForPlaylist("b"))
    }

    @Test
    fun movingDownInEditModeSavesTheNewOrderWithinEachKind() {
        folders.assignPlaylist(PlaylistFolderEntry("c", roadTrips, 1))
        openRoadTrips()
        view<View>(R.id.folder_edit).performClick()
        val list = rows(R.id.folder_recycler) { names(it).size == 3 && it.none { row -> row is LibraryRow.AddPlaylists } }

        folderScreen.onMoveBy(list.first(), 1) // a folder can't go below the playlists
        folderScreen.onMoveBy(item(list, "Alpha"), 1)
        settle()

        assertEquals(listOf(0, 2, 1), listOf(folders.getFolderById(monsoon)!!.sortOrder,
            folders.getEntryForPlaylist("a")!!.sortOrder, folders.getEntryForPlaylist("c")!!.sortOrder))
        assertEquals(listOf("[Monsoon]", "Charlie", "Alpha"), names(rows(R.id.folder_recycler) { names(it).getOrNull(1) == "Charlie" }))
    }

    @Test
    fun aFolderDeletedWhileOpenClosesItsScreen() {
        openRoadTrips()

        folders.deleteFolder(folders.getFolderById(roadTrips)!!)

        val deadline = System.currentTimeMillis() + 5_000
        while (current() !is PlaylistCatalogueFragment && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
            settle()
        }
        assertTrue(current() is PlaylistCatalogueFragment)
    }

    @Test
    fun thePlaylistsTabStaysActiveInsideAFolder() {
        openRoadTrips()
        val dock = activity.bind.navigationDock.dockItemsContainer
        val active = (0 until dock.childCount).map { dock.getChildAt(it) }
            .single { it.findViewById<View>(R.id.dock_item_root).background != null }
        assertEquals(R.id.playlistCatalogueFragment, active.tag)
    }

    @Test
    fun theFolderScreenColoursTheStatusBarAndGivesItBackOnTheWayOut() {
        openRoadTrips()
        assertEquals(android.graphics.Color.TRANSPARENT, activity.window.statusBarColor)

        activity.onBackPressedDispatcher.onBackPressed()
        settle()

        assertTrue(current() is PlaylistCatalogueFragment)
        assertTrue(activity.window.statusBarColor != android.graphics.Color.TRANSPARENT)
    }

    @Test
    fun theTilesTextFitsInsideThem() {
        rows { (it.firstOrNull() as? LibraryRow.Tiles)?.likedCount != null }
        val recycler = view<RecyclerView>(R.id.playlists_recycler)
        val tiles = recycler.getChildAt(0)
        // Large text is where the counts got cut off.
        listOf(R.id.tile_liked to R.id.tile_liked_count, R.id.tile_downloads to R.id.tile_downloads_count).forEach { (tileId, countId) ->
            val tile = tiles.findViewById<ViewGroup>(tileId)
            val count = tile.findViewById<TextView>(countId)
            assertTrue("count is shown", count.text.isNotEmpty())
            assertTrue("count ends inside the tile's padding", count.bottom <= tile.height - tile.paddingBottom)
        }
        assertEquals("both tiles are the same height",
            tiles.findViewById<View>(R.id.tile_liked).height, tiles.findViewById<View>(R.id.tile_downloads).height)
    }

    @Test
    fun openingWithTheDownloadedArgumentStartsOnThatFilter() {
        activity.navController.navigate(R.id.playlistCatalogueFragment, androidx.core.os.bundleOf(Constants.PLAYLIST_DOWNLOADED to Constants.PLAYLIST_DOWNLOADED))
        settle()

        assertEquals(R.id.playlists_filter_downloaded, view<com.google.android.material.chip.ChipGroup>(R.id.playlists_filters).checkedChipId)
    }

    companion object {
        val PLAYLISTS = """{"status":"ok","playlists":{"playlist":[
            {"id":"a","name":"Alpha","owner":"me","songCount":3,"duration":600},
            {"id":"b","name":"Bravo","owner":"me","songCount":4,"duration":900},
            {"id":"c","name":"Charlie","owner":"riya","songCount":5,"duration":300},
            {"id":"d","name":"Delta","owner":"me","songCount":2,"duration":120}]}}"""
    }
}
