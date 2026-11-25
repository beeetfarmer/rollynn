package com.cappielloantonio.tempo.ui.fragment

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.AlbumCatalogueAdapter
import com.cappielloantonio.tempo.ui.adapter.ArtistIndexAdapter
import com.cappielloantonio.tempo.util.ArtistRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Albums and Artists pages as the design draws them. */
// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class LibraryPagesTest {
    private val page = SongPageTestSupport()

    @Before
    fun setUp() {
        AppTestEnv.install()
        `when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(anyString(), anyInt(), anyInt(), any(), any())).thenAnswerOk(
            """{"status":"ok","albumList2":{"album":[
                {"id":"1","name":"Afterglow","artist":"Halcyon Drive","year":2022,"created":"2024-01-01T00:00:00Z"},
                {"id":"2","name":"Night Swim EP","artist":"Juno Park","year":2024,"created":"2024-03-01T00:00:00Z"},
                {"id":"3","name":"Quiet Static","artist":"Halcyon Drive","year":2020,"created":"2024-02-01T00:00:00Z"}]}}""",
        )
        `when`(AppTestEnv.subsonic.browsingClient.artists).thenAnswerOk(
            """{"status":"ok","artists":{"index":[{"name":"A","artist":[
                {"id":"a1","name":"Mira Vale","albumCount":2},
                {"id":"a2","name":"The Lanterns","albumCount":1},
                {"id":"a3","name":"Arjun","albumCount":3},
                {"id":"a4","name":"Kavya Rao","albumCount":1}]}]}}""",
        )
        page.start()
    }

    @After
    fun tearDown() = page.stop()

    private fun open(destination: Int, fromLibrary: Boolean = false) {
        if (fromLibrary) {
            page.activity.navController.navigate(R.id.libraryFragment)
            page.settle()
        }
        page.activity.navController.navigate(destination)
        page.settle()
    }

    private fun <T : View> view(id: Int): T = page.view(id)

    private fun layOut(recycler: RecyclerView) {
        recycler.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        recycler.layout(0, 0, 1080, 2000)
    }

    private fun pills(id: Int) = view<ChipGroup>(id).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }

    // Albums

    private val albumRecycler get() = view<RecyclerView>(R.id.album_catalogue_recycler_view)
    private val albums get() = albumRecycler.adapter as AlbumCatalogueAdapter
    private fun albumNames() = (0 until albums.itemCount).map { albums.getItem(it).name }

    @Test
    fun albumsHasTheBigTitleTheCountAndTheSortPills() {
        Preferences.setAlbumSortOrder(Constants.ALBUM_ORDER_BY_RECENTLY_ADDED)
        open(R.id.albumCatalogueFragment)
        val header = page.current().requireView()
        assertEquals("Albums", header.findViewById<TextView>(R.id.library_title).text.toString())
        assertEquals("3 albums", header.findViewById<TextView>(R.id.library_count).text.toString())
        assertEquals("Find in Albums", view<EditText>(R.id.library_find).hint.toString())
        assertEquals(
            listOf("Recently Added", "Title", "Artist", "Release Year", "Recently Played", "Most Played", "Random"),
            pills(R.id.album_sorts).map { it.text.toString() },
        )
        assertTrue(pills(R.id.album_sorts)[0].isChecked)
        assertEquals("newest added first", listOf("Night Swim EP", "Quiet Static", "Afterglow"), albumNames())
        assertTrue(albumRecycler.layoutManager is GridLayoutManager)
        assertEquals(2, (albumRecycler.layoutManager as GridLayoutManager).spanCount)
    }

    @Test
    fun releaseYearSortsNewestFirstShowsTheYearAndIsRemembered() {
        open(R.id.albumCatalogueFragment)
        pills(R.id.album_sorts).single { it.text == "Release Year" }.performClick()
        page.settle()
        assertEquals(listOf("Night Swim EP", "Afterglow", "Quiet Static"), albumNames())
        assertEquals(Constants.ALBUM_ORDER_BY_YEAR, Preferences.getAlbumSortOrder())
        layOut(albumRecycler)
        val first = albumRecycler.findViewHolderForAdapterPosition(0)!!.itemView
        assertEquals("Juno Park · 2024", first.findViewById<TextView>(R.id.artist_name_label).text.toString())
    }

    @Test
    fun findingMatchesTheArtistTooAndSaysWhenNothingDoes() {
        open(R.id.albumCatalogueFragment)
        view<EditText>(R.id.library_find).setText("halcyon")
        page.settle()
        assertEquals(setOf("Afterglow", "Quiet Static"), albumNames().toSet())
        assertFalse(view<View>(R.id.album_no_match).isShown)
        view<EditText>(R.id.library_find).setText("zzz")
        page.settle()
        assertTrue(view<View>(R.id.album_no_match).isShown)
    }

    @Test
    fun downloadedAlbumsWearABadge() {
        AppTestEnv.db.downloadDao().insert(Download("s1").apply { albumId = "2"; downloadState = 1; title = "Empty Highways" })
        Preferences.setAlbumSortOrder(Constants.ALBUM_ORDER_BY_NAME)
        open(R.id.albumCatalogueFragment)
        layOut(albumRecycler)
        val badge = { pos: Int -> albumRecycler.findViewHolderForAdapterPosition(pos)!!.itemView.findViewById<View>(R.id.album_downloaded).visibility }
        assertEquals("Afterglow", View.GONE, badge(0))
        assertEquals("Night Swim EP", View.VISIBLE, badge(1))
        assertEquals("Night Swim EP, downloaded", albumRecycler.findViewHolderForAdapterPosition(1)!!.itemView.contentDescription)
    }

    @Test
    fun theLibraryLinkShowsOnlyWhenOpenedFromLibrary() {
        open(R.id.albumCatalogueFragment)
        assertFalse("a tab of its own", view<View>(R.id.library_back).isShown)
        open(R.id.albumCatalogueFragment, fromLibrary = true)
        val back = view<TextView>(R.id.library_back)
        assertTrue(back.isShown)
        assertEquals("Library", back.text.toString())
        back.performClick()
        page.settle()
        assertTrue(page.current() is LibraryFragment)
    }

    // Artists

    private val artistRecycler get() = view<RecyclerView>(R.id.artist_catalogue_recycler_view)
    private val artists get() = artistRecycler.adapter as ArtistIndexAdapter
    private fun artistRows() = artists.currentList.map {
        when (it) {
            is ArtistRow.Letter -> "#${it.letter}"
            is ArtistRow.Artist -> it.artist.name
        }
    }

    @Test
    fun artistsListUnderLettersWithTheRail() {
        Preferences.setArtistCatalogueListMode(true)
        open(R.id.artistCatalogueFragment)
        assertEquals("Artists", view<TextView>(R.id.library_title).text.toString())
        assertEquals("4 artists", view<TextView>(R.id.library_count).text.toString())
        assertEquals(listOf("#A", "Arjun", "#K", "Kavya Rao", "#L", "The Lanterns", "#M", "Mira Vale"), artistRows())
        val rail = view<LinearLayout>(R.id.artist_rail)
        assertTrue(rail.isShown)
        assertEquals(listOf("A", "K", "L", "M"), (0 until rail.childCount).map { (rail.getChildAt(it) as TextView).text.toString() })
        assertTrue(view<View>(R.id.artist_view_list).isSelected)
        layOut(artistRecycler)
        val row = artistRecycler.findViewHolderForAdapterPosition(1)!!.itemView
        assertEquals("3 albums", row.findViewById<TextView>(R.id.artist_sub).text.toString())
        assertEquals("Arjun, 3 albums", row.contentDescription)
    }

    @Test
    fun tappingALetterJumpsToIt() {
        Preferences.setArtistCatalogueListMode(true)
        open(R.id.artistCatalogueFragment)
        val rail = view<LinearLayout>(R.id.artist_rail)
        (0 until rail.childCount).map { rail.getChildAt(it) as TextView }.single { it.text == "M" }.performClick()
        // A short window without the room left for the player, so the list has somewhere to scroll.
        artistRecycler.setPadding(0, 0, 0, 0)
        artistRecycler.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY))
        artistRecycler.layout(0, 0, 1080, 120)
        assertEquals("M's heading at the top", 6, (artistRecycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition())
    }

    @Test
    fun theGridShowsRoundTilesWithoutLettersAndIsRemembered() {
        Preferences.setArtistCatalogueListMode(true)
        open(R.id.artistCatalogueFragment)
        view<View>(R.id.artist_view_grid).performClick()
        page.settle()
        assertFalse(Preferences.isArtistCatalogueListMode())
        assertEquals(3, (artistRecycler.layoutManager as GridLayoutManager).spanCount)
        assertEquals(listOf("Arjun", "Kavya Rao", "The Lanterns", "Mira Vale"), artistRows())
        assertFalse(view<View>(R.id.artist_rail).isShown)
        assertTrue(view<View>(R.id.artist_view_grid).isSelected)
        assertFalse(view<View>(R.id.artist_view_list).isSelected)
    }

    @Test
    fun findingArtistsHidesTheRailAndSaysWhenNothingMatches() {
        Preferences.setArtistCatalogueListMode(true)
        open(R.id.artistCatalogueFragment)
        view<EditText>(R.id.library_find).setText("lan")
        page.settle()
        assertEquals(listOf("#L", "The Lanterns"), artistRows())
        assertFalse(view<View>(R.id.artist_rail).isShown)
        view<EditText>(R.id.library_find).setText("zzz")
        page.settle()
        assertTrue(view<View>(R.id.artist_no_match).isShown)
    }

    @Test
    fun albumsArtistsAndDownloadsTitlesMatchPlaylists() {
        fun look(page: Int, title: Int): List<Float> {
            open(page)
            val t = view<TextView>(title)
            return listOf(t.textSize, t.paddingStart.toFloat(), t.paddingTop.toFloat(), t.paddingBottom.toFloat(), t.typeface.style.toFloat())
        }
        val playlists = look(R.id.playlistCatalogueFragment, R.id.playlists_title)
        assertEquals("Albums", playlists, look(R.id.albumCatalogueFragment, R.id.library_title))
        assertEquals("Artists", playlists, look(R.id.artistCatalogueFragment, R.id.library_title))
        assertEquals("Downloads", playlists, look(R.id.downloadFragment, R.id.download_title))
    }
}
