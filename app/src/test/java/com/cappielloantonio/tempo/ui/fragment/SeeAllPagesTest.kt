package com.cappielloantonio.tempo.ui.fragment

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.AlbumCatalogueAdapter
import com.cappielloantonio.tempo.ui.adapter.ArtistIndexAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.fragment.SongListPageFragment.SongSort
import com.cappielloantonio.tempo.util.ArtistRow
import com.cappielloantonio.tempo.util.Constants
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import retrofit2.mock.Calls

/** The See all pages (songs, albums, artists) and Library's shortcut tiles, in the app's design. */
// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class SeeAllPagesTest {
    private val page = SongPageTestSupport()

    private val songsJson = """
        {"id":"s1","title":"Zephyr","artist":"Mira Vale","album":"Afterglow","isDir":false,"playCount":3,"starred":"2024-01-01T00:00:00Z"},
        {"id":"s2","title":"Ámbar","artist":"Juno Park","album":"Night Swim","isDir":false,"playCount":9},
        {"id":"s3","title":"Neon Tides","artist":"Arjun","album":"Quiet Static","isDir":false,"playCount":0}"""

    @Before
    fun setUp() {
        AppTestEnv.install()
        `when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(anyString(), anyInt(), anyInt(), any(), any())).thenAnswerOk(
            """{"status":"ok","albumList2":{"album":[
                {"id":"1","name":"Afterglow","artist":"Halcyon Drive","year":2022},
                {"id":"2","name":"Night Swim EP","artist":"Juno Park","year":2024},
                {"id":"3","name":"Quiet Static","artist":"Halcyon Drive","year":2020}]}}""",
        )
        `when`(AppTestEnv.subsonic.albumSongListClient.starred2).thenAnswerOk(
            """{"status":"ok","starred2":{"song":[$songsJson],"artist":[{"id":"a1"},{"id":"a2"},{"id":"a3"}]}}""",
        )
        val artists = mapOf("a1" to "The Lanterns", "a2" to "Mira Vale", "a3" to "Arjun")
        `when`(AppTestEnv.subsonic.browsingClient.getArtist(anyString())).thenAnswer { call ->
            val id = call.getArgument<String>(0)
            Calls.response(AppTestEnv.apiResponse("""{"status":"ok","artist":{"id":"$id","name":"${artists[id]}","albumCount":2}}"""))
        }
        page.start()
    }

    @After
    fun tearDown() = page.stop()

    private fun open(destination: Int, args: android.os.Bundle? = null, from: Int = R.id.homeFragment) {
        page.activity.navController.navigate(from)
        page.settle()
        page.activity.navController.navigate(destination, args)
        page.settle()
    }

    private fun <T : View> view(id: Int): T = page.view(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()
    private fun pills() = view<ChipGroup>(R.id.see_all_sorts).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }
    private fun pill(label: String) = pills().single { it.text == label }.performClick().also { page.settle() }

    private fun layOut(recycler: RecyclerView) {
        recycler.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        recycler.layout(0, 0, 1080, 2000)
    }

    // Songs

    private fun openSongs(from: Int = R.id.homeFragment) =
        open(R.id.songListPageFragment, bundleOf(Constants.MEDIA_STARRED to Constants.MEDIA_STARRED), from)

    private val songPage get() = page.current() as SongListPageFragment
    private fun shownTitles() = page.rows { it.firstOrNull() is SongRow.Track }.filterIsInstance<SongRow.Track>().map { it.song.title }

    @Test
    fun aSongListHasTheBackLinkBigTitleCountAndPlayShuffle() {
        openSongs()
        assertEquals("Home", text(R.id.library_back))
        assertEquals("Back to Home", view<View>(R.id.library_back).contentDescription.toString())
        assertEquals("Starred tracks", text(R.id.library_title))
        shownTitles()
        assertEquals("3 songs", text(R.id.library_count))
        assertTrue(view<View>(R.id.page_play).isShown)
        assertTrue(view<View>(R.id.page_shuffle).isShown)
        assertTrue(view<View>(R.id.page_play).isEnabled)
        assertEquals("Find in Starred tracks", view<EditText>(R.id.library_find).hint.toString())
        assertEquals(listOf("Default", "Title", "Artist"), pills().map { it.text.toString() })
        assertTrue(pills()[0].isChecked)
    }

    @Test
    fun theSongsKeepTheListsOwnOrderUntilAPillSortsThem() {
        openSongs()
        assertEquals(listOf("Zephyr", "Ámbar", "Neon Tides"), shownTitles())
        pill("Title")
        assertEquals("accents sort with their letter", listOf("Ámbar", "Neon Tides", "Zephyr"), shownTitles())
        assertEquals("playing follows the order shown", listOf("s2", "s3", "s1"), songPage.queue().map { it.id })
        pill("Artist")
        assertEquals(listOf("Neon Tides", "Ámbar", "Zephyr"), shownTitles())
    }

    @Test
    fun findingNarrowsTheSongsAndSaysWhenNothingMatches() {
        openSongs()
        shownTitles()
        view<EditText>(R.id.library_find).setText("juno")
        assertEquals(listOf("Ámbar"), page.rows { it.size == 1 && it[0] is SongRow.Track }.map { (it as SongRow.Track).song.title })
        assertEquals("the count is the whole list", "3 songs", text(R.id.library_count))
        view<EditText>(R.id.library_find).setText("zzz")
        page.rows { it.singleOrNull() is SongRow.Message }
        assertTrue(songPage.queue().isEmpty())
    }

    @Test
    fun theBackLinkReturnsWhereThePageWasOpened() {
        openSongs(from = R.id.libraryFragment)
        assertEquals("Library", text(R.id.library_back))
        view<View>(R.id.library_back).performClick()
        page.settle()
        assertTrue(page.current() is LibraryFragment)
    }

    @Test
    fun songRowsCarryTheirDetailsAndOnlyTopSongsShowPlays() {
        val songs = listOf(
            Child("s1", title = "Zephyr", artist = "Mira Vale", album = "Afterglow", playCount = 3),
            Child("s2", title = "Ámbar", artist = "Juno Park", album = null, playCount = 0, starred = java.util.Date()),
        )
        val label = { n: Int -> "$n plays" }
        val top = SongListPageFragment.rows(songs, "", SongSort.DEFAULT, setOf("s2"), plays = true, playLabel = label)
        assertEquals("3 plays", top[0].detail)
        assertNull("no plays, no label", top[1].detail)
        assertEquals("Mira Vale · Afterglow", top[0].subtitle)
        assertEquals("Juno Park", top[1].subtitle)
        assertFalse(top[0].downloaded)
        assertTrue(top[1].downloaded)
        assertFalse(top[0].liked)
        assertTrue(top[1].liked)
        assertEquals(listOf(0, 1), top.map { it.index })
        val plain = SongListPageFragment.rows(songs, "", SongSort.DEFAULT, emptySet(), plays = false, playLabel = label)
        assertTrue(plain.all { it.detail == null })
    }

    @Test
    fun sortedSongRowsKeepTheirPlaceInTheListAsTheirKey() {
        val songs = listOf(Child("x", title = "B"), Child("x", title = "A"))
        val rows = SongListPageFragment.rows(songs, "", SongSort.TITLE, emptySet(), false) { "" }
        assertEquals(listOf("A", "B"), rows.map { it.song.title })
        assertEquals("the same song twice still has two keys", listOf("1:x", "0:x"), rows.map { it.key })
    }

    // Albums

    private val albumList get() = view<RecyclerView>(R.id.see_all_list)
    private val albums get() = albumList.adapter as AlbumCatalogueAdapter
    private fun albumNames() = (0 until albums.itemCount).map { albums.getItem(it).name }

    @Test
    fun anAlbumListIsTheTwoColumnGridWithTheSharedHeader() {
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES))
        assertEquals("Home", text(R.id.library_back))
        assertEquals("New releases", text(R.id.library_title))
        assertEquals("3 albums", text(R.id.library_count))
        assertFalse("albums have no Play and Shuffle", view<View>(R.id.page_play).isShown)
        assertEquals(listOf("Default", "Title", "Artist", "Year"), pills().map { it.text.toString() })
        assertEquals(2, (albumList.layoutManager as GridLayoutManager).spanCount)
        assertEquals(listOf("Afterglow", "Night Swim EP", "Quiet Static"), albumNames())
    }

    @Test
    fun albumPillsSortAndDefaultPutsTheListsOrderBack() {
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES))
        pill("Year")
        assertEquals(listOf("Night Swim EP", "Afterglow", "Quiet Static"), albumNames())
        pill("Artist")
        assertEquals("Juno Park", albums.getItem(albums.itemCount - 1).artist)
        pill("Default")
        assertEquals(listOf("Afterglow", "Night Swim EP", "Quiet Static"), albumNames())
    }

    @Test
    fun newReleasesPutTheNewestAddedFirstAndUndatedAlbumsLast() {
        `when`(AppTestEnv.subsonic.albumSongListClient.getAlbumList2(anyString(), anyInt(), anyInt(), any(), any())).thenAnswerOk(
            """{"status":"ok","albumList2":{"album":[
                {"id":"1","name":"Undated"},
                {"id":"2","name":"Older","created":"2024-01-01T00:00:00Z"},
                {"id":"3","name":"Newer","created":"2024-06-01T00:00:00Z"}]}}""",
        )
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES))
        assertEquals(listOf("Newer", "Older", "Undated"), albumNames())
    }

    @Test
    fun findingAlbumsSaysWhenNothingMatches() {
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES))
        view<EditText>(R.id.library_find).setText("halcyon")
        page.settle()
        assertEquals(listOf("Afterglow", "Quiet Static"), albumNames())
        assertFalse(view<View>(R.id.see_all_message).isShown)
        view<EditText>(R.id.library_find).setText("zzz")
        page.settle()
        assertTrue(view<View>(R.id.see_all_message).isShown)
        assertEquals("No albums match.", text(R.id.see_all_message))
    }

    @Test
    fun downloadedAlbumsWearTheirBadge() {
        AppTestEnv.db.downloadDao().insert(Download("s9").apply { albumId = "2"; downloadState = 1; title = "Empty Highways" })
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUM_NEW_RELEASES to Constants.ALBUM_NEW_RELEASES))
        layOut(albumList)
        assertEquals(View.VISIBLE, albumList.findViewHolderForAdapterPosition(1)!!.itemView.findViewById<View>(R.id.album_downloaded).visibility)
        assertEquals(View.GONE, albumList.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.album_downloaded).visibility)
    }

    @Test
    fun aGivenListOfAlbumsIsTitledWithItsName() {
        val given = arrayListOf(com.cappielloantonio.tempo.subsonic.models.AlbumID3(id = "9", name = "Gift"))
        open(R.id.albumListPageFragment, bundleOf(Constants.ALBUMS_OBJECT to given, Constants.ALBUM_LIST_TITLE to "Picked for you"))
        assertEquals("Picked for you", text(R.id.library_title))
        assertEquals(listOf("Gift"), albumNames())
    }

    // Artists

    private val artistAdapter get() = view<RecyclerView>(R.id.see_all_list).adapter as ArtistIndexAdapter
    private fun artistNames() = artistAdapter.currentList.map { (it as ArtistRow.Artist).artist.name }

    @Test
    fun anArtistListUsesTheArtistsPageRowsAndSortsByNameIgnoringThe() {
        open(R.id.artistListPageFragment, bundleOf(Constants.ARTIST_STARRED to Constants.ARTIST_STARRED), from = R.id.libraryFragment)
        assertEquals("Library", text(R.id.library_back))
        assertEquals("Starred artists", text(R.id.library_title))
        assertEquals("3 artists", text(R.id.library_count))
        assertEquals(listOf("Default", "Name"), pills().map { it.text.toString() })
        assertEquals(listOf("The Lanterns", "Mira Vale", "Arjun"), artistNames())
        pill("Name")
        assertEquals(listOf("Arjun", "The Lanterns", "Mira Vale"), artistNames())
        view<EditText>(R.id.library_find).setText("mira")
        page.settle()
        assertEquals(listOf("Mira Vale"), artistNames())
    }

    @Test
    fun artistRowsMatchIgnoringCaseAndAccents() {
        val list = listOf(ArtistID3(id = "1", name = "Beyoncé"), ArtistID3(id = "2", name = "the Band"), ArtistID3(id = "3", name = "Adele"))
        assertEquals(listOf("Beyoncé"), ArtistListPageFragment.rows(list, "BEYONCE", false).map { (it as ArtistRow.Artist).artist.name })
        assertEquals(listOf("Adele", "the Band", "Beyoncé"), ArtistListPageFragment.rows(list, " ", true).map { (it as ArtistRow.Artist).artist.name })
    }

    @Test
    fun seeAllMatchingLooksAtEveryFieldAndAnEmptyQueryMatchesAll() {
        assertTrue(SeeAll.matches("", null))
        assertTrue(SeeAll.matches("  ", "x"))
        assertTrue(SeeAll.matches("park", "Ámbar", "Juno Park"))
        assertTrue(SeeAll.matches("amb", "Ámbar"))
        assertFalse(SeeAll.matches("zzz", "Ámbar", null))
    }

    // Music videos

    @Test
    fun musicVideosHaveTheSharedHeaderWithServerSortPillsAndNoFind() {
        com.cappielloantonio.tempo.util.Preferences.setMusicVideoCatalogueSort(com.cappielloantonio.tempo.util.Preferences.MUSIC_VIDEO_SORT_ALPHABETICAL)
        open(R.id.musicVideoCatalogueFragment, from = R.id.libraryFragment)
        assertEquals("Library", text(R.id.library_back))
        assertEquals("Music Videos", text(R.id.library_title))
        assertEquals(listOf("Date added", "Alphabetically"), pills().map { it.text.toString() })
        assertTrue("the stored sort is ticked", pills()[1].isChecked)
        assertFalse("the server sorts a library too big to hold, so there is no find", view<View>(R.id.library_find).isShown)
        assertFalse(view<View>(R.id.page_play).isShown)
        assertEquals(2, (view<RecyclerView>(R.id.see_all_list).layoutManager as GridLayoutManager).spanCount)
    }

    @Test
    fun aVideoSortPillIsRemembered() {
        open(R.id.musicVideoCatalogueFragment)
        pill("Date added")
        assertEquals(com.cappielloantonio.tempo.util.Preferences.MUSIC_VIDEO_SORT_DATE_ADDED,
            com.cappielloantonio.tempo.util.Preferences.getMusicVideoCatalogueSort())
    }

    @Test
    fun noVideosSaysSoWithACountOfNone() {
        open(R.id.musicVideoCatalogueFragment)
        assertEquals("0 videos", text(R.id.library_count))
        assertTrue(view<View>(R.id.see_all_message).isShown)
        assertEquals("Nothing here yet", text(R.id.see_all_message))
    }

    @Test
    fun anArtistsVideosAreTitledWithTheirNameWithoutPills() {
        open(R.id.musicVideoListPageFragment, bundleOf(Constants.MUSIC_VIDEO_ARTIST_ID to "p1", Constants.MUSIC_VIDEO_ARTIST_NAME to "Mira Vale"))
        assertEquals("Home", text(R.id.library_back))
        assertEquals("Mira Vale", text(R.id.library_title))
        assertFalse("nothing to sort", (view<View>(R.id.see_all_sorts).parent as View).isShown)
        assertFalse(view<View>(R.id.library_find).isShown)
    }

    @Test
    fun videoTilesShowTheirArtTitleDetailsAndLength() {
        open(R.id.musicVideoCatalogueFragment)
        val list = view<RecyclerView>(R.id.see_all_list)
        val adapter = list.adapter as com.cappielloantonio.tempo.ui.adapter.MusicVideoHorizontalAdapter
        adapter.addItems(listOf(
            com.cappielloantonio.tempo.popinn.PopinnVideo(id = "v1", title = "Neon Tides", artistName = "Mira Vale", album = "Afterglow", duration = 245),
            com.cappielloantonio.tempo.popinn.PopinnVideo(id = "v2", title = "Static", artistName = "Arjun"),
        ))
        layOut(list)
        val first = list.findViewHolderForAdapterPosition(0)!!.itemView
        assertEquals("Neon Tides", first.findViewById<TextView>(R.id.search_card_title).text.toString())
        assertEquals("Mira Vale · Afterglow", first.findViewById<TextView>(R.id.search_card_subtitle).text.toString())
        assertEquals("4:05", first.findViewById<TextView>(R.id.search_card_duration).text.toString())
        assertEquals("no length, no badge", View.GONE, list.findViewHolderForAdapterPosition(1)!!.itemView.findViewById<View>(R.id.search_card_duration).visibility)
        assertTrue("tiles sit side by side", list.findViewHolderForAdapterPosition(1)!!.itemView.left > first.left)
    }

    // Library

    private fun tiles(): List<View> {
        val entries = view<LinearLayout>(R.id.library_entries)
        return (0 until entries.childCount).flatMap { r -> (entries.getChildAt(r) as LinearLayout).let { row -> (0 until row.childCount).map { row.getChildAt(it) } } }
    }

    private fun tile(label: String) = tiles().single { it.findViewById<TextView>(R.id.library_entry_label).text == label }

    @Test
    fun libraryOpensWithShortcutTilesTwoToARow() {
        page.activity.navController.navigate(R.id.libraryFragment)
        page.settle()
        assertEquals(listOf("Playlists", "Liked Songs", "Albums", "Artists", "Genres", "Downloads"),
            tiles().map { it.findViewById<TextView>(R.id.library_entry_label).text.toString() })
        assertEquals(3, view<LinearLayout>(R.id.library_entries).childCount)
    }

    @Test
    fun eachLibraryTileOpensItsPage() {
        val expected = mapOf(
            "Playlists" to R.id.playlistCatalogueFragment,
            "Liked Songs" to R.id.likedSongsFragment,
            "Albums" to R.id.albumCatalogueFragment,
            "Artists" to R.id.artistCatalogueFragment,
            "Genres" to R.id.genreCatalogueFragment,
            "Downloads" to R.id.downloadFragment,
        )
        for ((label, destination) in expected) {
            page.activity.navController.navigate(R.id.libraryFragment)
            page.settle()
            tile(label).performClick()
            page.settle()
            assertEquals(label, destination, page.activity.navController.currentDestination?.id)
        }
    }

    @Test
    fun thePlaylistsTileAsksForEveryPlaylist() {
        page.activity.navController.navigate(R.id.libraryFragment)
        page.settle()
        tile("Playlists").performClick()
        page.settle()
        assertEquals(Constants.PLAYLIST_ALL, page.current().requireArguments().getString(Constants.PLAYLIST_ALL))
    }
}
