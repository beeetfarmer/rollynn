package com.cappielloantonio.tempo.ui.fragment

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.adapter.DownloadHorizontalAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.adapter.SongRowAdapter
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.junit.After
import org.junit.Assert.assertEquals
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.cappielloantonio.tempo.ui.menu.FloatingMenu

/** Downloads: Collections as before, and the new Songs list with sizes, sorts and the A–Z rail. */
// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class DownloadFragmentTest {
    private val page = SongPageTestSupport()

    @Before
    fun setUp() {
        AppTestEnv.install()
        page.start()
    }

    @After
    fun tearDown() = page.stop()

    /** Inserted oldest first, so the last one is the most recent download. */
    private fun download(vararg songs: Triple<String, String, Long>) = songs.forEachIndexed { i, (title, artist, size) ->
        AppTestEnv.db.downloadDao().insert(Download("s$i").apply {
            this.title = title; this.artist = artist; album = "LP"; this.size = size; downloadState = 1
        })
    }

    private fun open() {
        page.activity.navController.navigate(R.id.downloadFragment)
        page.settle()
    }

    private fun <T : View> view(id: Int): T = page.view(id)
    private val recycler get() = view<RecyclerView>(R.id.downloaded_recycler_view)
    private fun pills() = view<ChipGroup>(R.id.download_sorts).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }

    private fun songRows(check: (List<String>) -> Boolean = { true }): List<String> {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            page.settle()
            val rows = (recycler.adapter as SongRowAdapter).currentList.map {
                when (it) {
                    is SongRow.Header -> "#${it.label}"
                    is SongRow.Track -> it.song.title!!
                    else -> "?"
                }
            }
            if (check(rows)) return rows
            if (System.currentTimeMillis() > deadline) throw AssertionError("rows are $rows")
            Thread.sleep(5)
        }
    }

    private val tracks = arrayOf(
        Triple("Neon Tides", "Halcyon Drive", 8_000_000L),
        Triple("After Hours", "The Lanterns", 9_000_000L),
        Triple("Bright Monsoon", "Kavya Rao", 3_000_000L),
    )

    @Test
    fun opensOnCollectionsWithTheTitleAndSettings() {
        download(*tracks)
        open()
        assertEquals("Downloads", view<TextView>(R.id.download_title).text.toString())
        assertEquals("Download settings", view<View>(R.id.download_settings).contentDescription)
        assertTrue(view<View>(R.id.download_show_collections).isSelected)
        assertTrue(recycler.adapter is DownloadHorizontalAdapter)
        assertTrue(view<View>(R.id.download_collections_controls).isShown)
        assertFalse(view<View>(R.id.download_songs_controls).isShown)
    }

    @Test
    fun songsListsEverySongUnderLettersWithItsSize() {
        download(*tracks)
        open()
        view<View>(R.id.download_show_songs).performClick()
        assertEquals(listOf("#A", "After Hours", "#B", "Bright Monsoon", "#N", "Neon Tides"), songRows { it.size == 6 })
        assertTrue(view<View>(R.id.download_songs_controls).isShown)
        assertFalse(view<View>(R.id.download_collections_controls).isShown)
        assertEquals("3 songs · 20 MB", view<TextView>(R.id.download_summary).text.toString())
        assertEquals(listOf("Title", "Artist", "Recently Downloaded", "Size"), pills().map { it.text.toString() })
        val row = (recycler.adapter as SongRowAdapter).currentList.filterIsInstance<SongRow.Track>().first()
        assertEquals("The Lanterns · LP", row.subtitle)
        assertEquals("9.0 MB", row.detail)
        val rail = view<LinearLayout>(R.id.download_rail)
        assertEquals(listOf("A", "B", "N"), (0 until rail.childCount).map { (rail.getChildAt(it) as TextView).text.toString() })
    }

    @Test
    fun theOtherSortsReorderAndDropTheLetters() {
        download(*tracks)
        open()
        view<View>(R.id.download_show_songs).performClick()
        songRows { it.size == 6 }
        pills().single { it.text == "Size" }.performClick()
        assertEquals(listOf("After Hours", "Neon Tides", "Bright Monsoon"), songRows { it.size == 3 })
        assertFalse("no letters, no rail", view<View>(R.id.download_rail).isShown)
        pills().single { it.text == "Recently Downloaded" }.performClick()
        assertEquals("the last downloaded first", listOf("Bright Monsoon", "After Hours", "Neon Tides"), songRows { it.first() == "Bright Monsoon" })
    }

    @Test
    fun findingFiltersTheSongs() {
        download(*tracks)
        open()
        view<View>(R.id.download_show_songs).performClick()
        songRows { it.size == 6 }
        view<View>(R.id.download_songs_controls).findViewById<EditText>(R.id.library_find).setText("kavya")
        assertEquals(listOf("#B", "Bright Monsoon"), songRows { it.size == 2 })
        view<View>(R.id.download_songs_controls).findViewById<EditText>(R.id.library_find).setText("zzz")
        songRows { it.isEmpty() }
        assertTrue(view<View>(R.id.download_no_match).isShown)
    }

    @Test
    fun theChoiceOfSongsAndItsSortStayAfterLeaving() {
        download(*tracks)
        open()
        view<View>(R.id.download_show_songs).performClick()
        songRows { it.size == 6 }
        pills().single { it.text == "Size" }.performClick()
        page.activity.navController.navigate(R.id.settingsFragment)
        page.settle()
        page.activity.navController.popBackStack()
        page.settle()
        assertTrue(view<View>(R.id.download_show_songs).isSelected)
        assertTrue(pills().single { it.text == "Size" }.isChecked)
        assertEquals(listOf("After Hours", "Neon Tides", "Bright Monsoon"), songRows { it.size == 3 })
    }

    @Test
    fun settingsOffersGroupingOnlyForCollections() {
        download(*tracks)
        open()
        view<View>(R.id.download_settings).performClick()
        val menu = FloatingMenu.latest!!
        assertTrue("Group by album" in menu.labels())
        assertTrue("Delete all downloads" in menu.labels())
        menu.dismiss()
        view<View>(R.id.download_show_songs).performClick()
        page.settle()
        view<View>(R.id.download_settings).performClick()
        val songsMenu = FloatingMenu.latest!!
        assertFalse("Group by album" in songsMenu.labels())
        assertTrue("Delete all downloads" in songsMenu.labels())
        songsMenu.dismiss()
    }

    @Test
    fun theSettingsMenuTicksTheCurrentGroupingAndSwitchesIt() {
        download(*tracks)
        open()
        view<View>(R.id.download_settings).performClick()
        FloatingMenu.latest!!.click("Group by artist")
        page.settle()
        assertEquals(Constants.DOWNLOAD_TYPE_ARTIST, Preferences.getDefaultDownloadViewType())
    }

    @Test
    fun nothingDownloadedShowsTheEmptyState() {
        open()
        assertTrue(view<View>(R.id.empty_download_layout).isShown)
        assertFalse(view<View>(R.id.download_songs_controls).isShown)
        assertFalse(view<View>(R.id.download_collections_controls).isShown)
    }
}
