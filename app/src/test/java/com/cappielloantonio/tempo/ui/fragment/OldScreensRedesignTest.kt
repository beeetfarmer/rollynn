package com.cappielloantonio.tempo.ui.fragment

import android.util.TypedValue
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.subsonic.models.MusicFolder
import com.cappielloantonio.tempo.subsonic.models.PodcastChannel
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.GenreTileAdapter
import com.cappielloantonio.tempo.ui.fragment.GenreCatalogueFragment.GenreSort
import com.cappielloantonio.tempo.ui.menu.FloatingMenu
import com.cappielloantonio.tempo.util.Constants
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The screens that still had the old look: Genres and Mix genres, music folders, the Album and
 * Artist page bars, podcasts, the equalizer, metadata settings, and the dialogs' shared theme.
 */
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class OldScreensRedesignTest {
    private val page = SongPageTestSupport()

    @Before
    fun setUp() {
        AppTestEnv.install()
        `when`(AppTestEnv.subsonic.browsingClient.genres).thenAnswerOk(
            """{"status":"ok","genres":{"genre":[
                {"value":"Rock","songCount":12,"albumCount":3},
                {"value":"Ambient","songCount":40,"albumCount":5},
                {"value":"Jazz","songCount":7,"albumCount":2},
                {"value":"","songCount":1,"albumCount":1}]}}""",
        )
        `when`(AppTestEnv.subsonic.browsingClient.getMusicDirectory(anyString())).thenAnswerOk(
            """{"status":"ok","directory":{"id":"d1","name":"Late Night Folder","child":[
                {"id":"d2","title":"Demos","isDir":true},
                {"id":"s1","title":"Neon Tides","artist":"Arjun","isDir":false}]}}""",
        )
        `when`(AppTestEnv.subsonic.browsingClient.getIndexes(anyString(), isNull())).thenAnswerOk(
            """{"status":"ok","indexes":{"index":[{"name":"A","artist":[{"id":"ar1","name":"Arjun"}]}]}}""",
        )
        `when`(AppTestEnv.subsonic.podcastClient.getPodcasts(anyBoolean(), isNull())).thenAnswerOk(
            """{"status":"ok","podcasts":{"channel":[
                {"id":"p1","title":"Night Signals","description":"Late radio"},
                {"id":"p2","title":"Morning Grid","description":"Early radio"}]}}""",
        )
        page.start()
    }

    @After
    fun tearDown() {
        FloatingMenu.latest?.dismiss()
        page.stop()
    }

    private fun open(destination: Int, args: android.os.Bundle? = null) {
        page.activity.navController.navigate(R.id.homeFragment)
        page.settle()
        page.activity.navController.navigate(destination, args)
        page.settle()
    }

    private fun <T : View> view(id: Int): T = page.view(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()
    private fun destination() = page.activity.navController.currentDestination?.id

    private fun layOut(recycler: RecyclerView) {
        recycler.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        recycler.layout(0, 0, 1080, 2400)
    }

    private fun genre(name: String, songs: Int) = Genre(name, songs, 1)

    // Genres

    @Test
    fun genresAreSearchsColouredTilesUnderTheSharedHeader() {
        open(R.id.genreCatalogueFragment)
        assertEquals("Home", text(R.id.library_back))
        assertEquals("Genres", text(R.id.library_title))
        assertEquals("the blank genre isn't counted as a tile", "4 genres", text(R.id.library_count))
        val list = view<RecyclerView>(R.id.see_all_list)
        val tiles = list.adapter as GenreTileAdapter
        assertEquals(listOf("Ambient", "Jazz", "Rock"), tiles.genres.map { it.genre })
        layOut(list)
        val first = list.getChildAt(0)
        assertEquals("Ambient", first.findViewById<TextView>(R.id.search_category_name).text.toString())
        assertTrue("tiles are rounded", first.clipToOutline)
    }

    @Test
    fun genrePillsSortByNameMostSongsOrRandom() {
        open(R.id.genreCatalogueFragment)
        val pills = view<ChipGroup>(R.id.see_all_sorts).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }
        assertEquals(listOf("Name", "Most songs", "Random"), pills.map { it.text.toString() })
        pills[1].performClick()
        page.settle()
        val tiles = view<RecyclerView>(R.id.see_all_list).adapter as GenreTileAdapter
        assertEquals(listOf("Ambient", "Rock", "Jazz"), tiles.genres.map { it.genre })
    }

    @Test
    fun findingAGenreNarrowsTheTilesAndSaysWhenNothingMatches() {
        open(R.id.genreCatalogueFragment)
        view<EditText>(R.id.library_find).setText("ja")
        page.settle()
        val tiles = view<RecyclerView>(R.id.see_all_list).adapter as GenreTileAdapter
        assertEquals(listOf("Jazz"), tiles.genres.map { it.genre })
        view<EditText>(R.id.library_find).setText("zzz")
        page.settle()
        assertTrue(view<View>(R.id.see_all_message).isShown)
        assertEquals("No genres match.", text(R.id.see_all_message))
    }

    @Test
    fun tappingAGenreOpensItsSongs() {
        open(R.id.genreCatalogueFragment)
        val list = view<RecyclerView>(R.id.see_all_list)
        layOut(list)
        list.getChildAt(0).performClick()
        page.settle()
        assertEquals(R.id.songListPageFragment, destination())
        assertEquals("Ambient", text(R.id.library_title))
    }

    @Test
    fun theMixGenresLinkOpensTheMixPage() {
        open(R.id.genreCatalogueFragment)
        assertEquals("Mix genres", text(R.id.see_all_link))
        view<View>(R.id.see_all_link).performClick()
        page.settle()
        assertEquals(R.id.filterFragment, destination())
    }

    @Test
    fun sortedDropsBlankGenresMatchesAndKeepsRandomSteadyForASeed() {
        val genres = listOf(genre("Rock", 2), genre("ambient", 9), genre("Électro", 5), Genre(null, 3, 1), genre(" ", 1))
        assertEquals(listOf("ambient", "Électro", "Rock"), GenreCatalogueFragment.sorted(genres, "", GenreSort.NAME, 1).map { it.genre })
        assertEquals(listOf("ambient", "Électro", "Rock"), GenreCatalogueFragment.sorted(genres, "", GenreSort.SONGS, 1).map { it.genre })
        assertEquals("accents are ignored when finding", listOf("Électro"), GenreCatalogueFragment.sorted(genres, "elec", GenreSort.NAME, 1).map { it.genre })
        val once = GenreCatalogueFragment.sorted(genres, "", GenreSort.RANDOM, 42)
        assertEquals(once, GenreCatalogueFragment.sorted(genres, "", GenreSort.RANDOM, 42))
        assertEquals(3, once.size)
    }

    @Test
    fun mostSongsBreaksTiesByName() {
        val genres = listOf(genre("Rock", 5), genre("Blues", 5), genre("Jazz", 9))
        assertEquals(listOf("Jazz", "Blues", "Rock"), GenreCatalogueFragment.sorted(genres, "", GenreSort.SONGS, 0).map { it.genre })
    }

    // Mix genres

    private fun chips() = view<ChipGroup>(R.id.filters_chips_group).let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }

    @Test
    fun mixGenresAsksForTwoBeforeItCanPlay() {
        open(R.id.filterFragment)
        assertEquals("Mix genres", text(R.id.library_title))
        assertEquals(listOf("Ambient", "Jazz", "Rock"), chips().map { it.text.toString() })
        val button = view<MaterialButton>(R.id.finish_filtering_text_view_clickable)
        assertFalse(button.isEnabled)
        assertEquals("Pick two or more genres", button.text.toString())
        chips()[0].performClick()
        assertFalse(button.isEnabled)
        chips()[2].performClick()
        assertTrue(button.isEnabled)
        assertEquals("Show songs from 2 genres", button.text.toString())
        button.performClick()
        page.settle()
        assertEquals(R.id.songListPageFragment, destination())
    }

    @Test
    fun findingInMixGenresKeepsThePicks() {
        open(R.id.filterFragment)
        chips().single { it.text == "Jazz" }.performClick()
        view<EditText>(R.id.library_find).setText("ja")
        assertEquals(listOf("Jazz"), chips().map { it.text.toString() })
        assertTrue("a pick survives finding", chips()[0].isChecked)
        view<EditText>(R.id.library_find).setText("")
        assertEquals(3, chips().size)
        chips().single { it.text == "Jazz" }.performClick()
    }

    // Music folders

    @Test
    fun aMusicFolderHasTheSharedHeaderWithItsName() {
        open(R.id.indexFragment, bundleOf(Constants.MUSIC_FOLDER_OBJECT to MusicFolder("f1", "Music")))
        assertEquals("Home", text(R.id.library_back))
        assertEquals("Music", text(R.id.library_title))
        assertTrue(view<View>(R.id.library_back).isShown)
    }

    @Test
    fun aFolderNamesItselfAndOffersDownloadWhenItHasSongs() {
        open(R.id.directoryFragment, bundleOf(Constants.MUSIC_DIRECTORY_ID to "d1"))
        assertEquals("Late Night Folder", text(R.id.library_title))
        assertTrue(view<View>(R.id.directory_download).isShown)
        assertEquals("Download all", text(R.id.directory_download))
    }

    @Test
    fun aFolderOfOnlyFoldersHasNoDownload() {
        `when`(AppTestEnv.subsonic.browsingClient.getMusicDirectory(anyString())).thenAnswerOk(
            """{"status":"ok","directory":{"id":"d1","name":"Archive","child":[{"id":"d2","title":"Demos","isDir":true}]}}""",
        )
        open(R.id.directoryFragment, bundleOf(Constants.MUSIC_DIRECTORY_ID to "d1"))
        assertEquals("Archive", text(R.id.library_title))
        assertFalse(view<View>(R.id.directory_download).isShown)
    }

    @Test
    fun theFolderBackLinkGoesBack() {
        open(R.id.directoryFragment, bundleOf(Constants.MUSIC_DIRECTORY_ID to "d1"))
        view<View>(R.id.library_back).performClick()
        page.settle()
        assertEquals(R.id.homeFragment, destination())
    }

    // Album and Artist pages

    @Test
    fun theAlbumPageHasTheBackLinkAndMoreButtonInsteadOfAToolbar() {
        open(R.id.albumPageFragment, bundleOf(Constants.ALBUM_OBJECT to AlbumID3("al1").apply { name = "Night Swim"; artist = "Juno" }))
        assertEquals("Home", text(R.id.page_back))
        assertEquals("Back to Home", view<View>(R.id.page_back).contentDescription.toString())
        assertEquals("More options", view<View>(R.id.page_more).contentDescription.toString())
        view<View>(R.id.page_back).performClick()
        page.settle()
        assertEquals(R.id.homeFragment, destination())
    }

    @Test
    fun theArtistPagesMoreButtonOpensTheArtistSheet() {
        open(R.id.artistPageFragment, bundleOf(Constants.ARTIST_OBJECT to ArtistID3().apply { id = "ar1"; name = "Juno" }))
        assertEquals("Home", text(R.id.page_back))
        view<View>(R.id.page_more).performClick()
        page.settle()
        assertEquals(R.id.artistBottomSheetDialog, destination())
    }

    @Test
    fun theTopBarTakesTheColourThatReadsOnTheArt() {
        open(R.id.albumPageFragment, bundleOf(Constants.ALBUM_OBJECT to AlbumID3("al1").apply { name = "Night Swim" }))
        val bar = com.cappielloantonio.tempo.databinding.ViewPageTopBarBinding.bind(view(R.id.page_top_bar))
        PageTopBar.tint(bar, android.graphics.Color.BLACK)
        assertEquals(android.graphics.Color.BLACK, bar.pageBack.currentTextColor)
        assertEquals(android.graphics.Color.BLACK, bar.pageMore.imageTintList!!.defaultColor)
    }

    // Podcasts

    @Test
    fun thePodcastListHasTheSharedHeaderAndFindsChannels() {
        open(R.id.podcastChannelCatalogueFragment)
        assertEquals("Home", text(R.id.library_back))
        val list = view<RecyclerView>(R.id.podcast_channel_catalogue_recycler_view)
        page.settle()
        assertEquals(2, list.adapter!!.itemCount)
        assertFalse("no sort pills for one order", (view<View>(R.id.see_all_sorts).parent as View).isShown)
        view<EditText>(R.id.library_find).setText("night")
        page.settle()
        assertEquals(1, list.adapter!!.itemCount)
    }

    @Test
    fun aPodcastChannelIsTitledAndFiltersFromAFloatingMenu() {
        val channel = PodcastChannel(id = "p1", title = "Night Signals", description = "Late radio")
        open(R.id.podcastChannelPageFragment, bundleOf(Constants.PODCAST_CHANNEL_OBJECT to channel))
        assertEquals("Night Signals", text(R.id.library_title))
        view<View>(R.id.podcast_episodes_filter_image_view).performClick()
        val menu = FloatingMenu.latest!!
        assertEquals(listOf("All", "Downloaded"), menu.labels())
    }

    // Equalizer and metadata

    @Test
    fun theEqualizerHasTheSharedHeader() {
        open(R.id.equalizerFragment)
        assertEquals("Equalizer", text(R.id.library_title))
        assertEquals("Home", text(R.id.library_back))
    }

    @Test
    fun metadataSettingsHaveTheSharedHeader() {
        open(R.id.metadataConfigurationFragment)
        assertEquals(page.activity.getString(R.string.settings_configure_metadata), text(R.id.library_title))
        assertTrue(view<View>(R.id.library_back).isShown)
    }

    // Dialogs

    @Test
    fun everyAlertDialogUsesTheAppsDialogTheme() {
        val value = TypedValue()
        assertTrue(page.activity.theme.resolveAttribute(com.google.android.material.R.attr.materialAlertDialogTheme, value, true))
        assertEquals(R.style.AppAlertDialog, value.resourceId)
    }

    @Test
    fun anAlertDialogsButtonsArePillsInTheAppsType() {
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(page.activity)
            .setTitle("Server unreachable").setMessage("Try again later.")
            .setPositiveButton("Retry", null).setNegativeButton("Cancel", null).show()
        page.settle()
        val positive = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE) as MaterialButton
        val negative = dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE) as MaterialButton
        assertFalse(positive.isAllCaps)
        val enabled = intArrayOf(android.R.attr.state_enabled)
        assertNotEquals("the two buttons differ, filled and tonal",
            positive.backgroundTintList?.getColorForState(enabled, 0), negative.backgroundTintList?.getColorForState(enabled, 0))
        dialog.dismiss()
    }

    @Test
    fun dialogTextFieldsAreFilledRoundedFields() {
        val root = android.view.LayoutInflater.from(page.activity).inflate(R.layout.dialog_playlist_editor, null)
        val field = findField(root)
        assertEquals(TextInputLayout.BOX_BACKGROUND_FILLED, field.boxBackgroundMode)
        assertEquals(0, field.boxStrokeWidth)
    }

    private fun findField(view: View): TextInputLayout {
        if (view is TextInputLayout) return view
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) runCatching { return findField(view.getChildAt(i)) }
        throw NoSuchElementException("no text field")
    }
}
