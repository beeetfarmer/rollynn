package com.cappielloantonio.tempo.ui.fragment

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.popinn.PopinnApi
import com.cappielloantonio.tempo.popinn.PopinnArtist
import com.cappielloantonio.tempo.popinn.PopinnClient
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.popinn.PopinnVideoPage
import com.cappielloantonio.tempo.popinn.pickerArtists
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.menu.ArtistPickerSheet
import com.cappielloantonio.tempo.viewmodel.MusicVideoCatalogueViewModel
import com.google.android.material.chip.Chip
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import retrofit2.mock.Calls
import java.time.Duration

/**
 * The music video artist filter: one pill that opens a searchable sheet, which only ever asks
 * the server for a screenful of artists.
 */
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class MusicVideoArtistFilterTest {
    private val page = SongPageTestSupport()
    private lateinit var api: PopinnApi

    private val busiest = listOf(
        PopinnArtist(id = "a1", name = "Arjun", videoCount = 4),
        PopinnArtist(id = "a2", name = "Mira Vale", videoCount = 12),
        PopinnArtist(id = "a3", name = "No Videos", videoCount = 0),
        PopinnArtist(id = "a4", name = "Juno Park", videoCount = 12),
    )

    @Before
    fun setUp() {
        AppTestEnv.install()
        api = mock(PopinnApi::class.java)
        `when`(api.searchArtists(anyString(), anyInt())).thenAnswer { call ->
            Calls.response(when (call.getArgument<String>(0)) {
                "" -> busiest
                "mira" -> listOf(busiest[1])
                else -> emptyList()
            })
        }
        `when`(api.getVideos(any(), any(), anyString(), anyString(), anyInt(), anyInt())).thenAnswer { call ->
            Calls.response(if (call.getArgument<String?>(0) == "a2")
                PopinnVideoPage(listOf(PopinnVideo(id = "v2", title = "Neon Tides", artistName = "Mira Vale")), 1)
                else PopinnVideoPage(listOf(PopinnVideo(id = "v1", title = "Everyone", artistName = "Arjun")), 1))
        }
        PopinnClient.testApi = api
        page.start()
    }

    @After
    fun tearDown() {
        PopinnClient.testApi = null
        model().artistId = null
        model().artistName = null
        page.stop()
    }

    private fun model() = androidx.lifecycle.ViewModelProvider(page.activity)[MusicVideoCatalogueViewModel::class.java]

    private fun open() {
        page.activity.navController.navigate(R.id.homeFragment)
        page.settle()
        page.activity.navController.navigate(R.id.musicVideoCatalogueFragment)
        page.settle()
    }

    private fun pill() = page.view<Chip>(R.id.music_video_artist_pill)

    private fun sheet() = page.current().childFragmentManager.findFragmentByTag(ArtistPickerSheet.REQUEST) as ArtistPickerSheet?

    private fun sheetNames(): List<String> {
        val list = sheet()!!.requireView().findViewById<RecyclerView>(R.id.artist_picker_list)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 2000)
        return (0 until list.childCount).map { list.getChildAt(it).findViewById<TextView>(R.id.artist_picker_name).text.toString() }
    }

    private fun openSheet() {
        pill().performClick()
        page.settle()
    }

    private fun pick(name: String) {
        val list = sheet()!!.requireView().findViewById<RecyclerView>(R.id.artist_picker_list)
        sheetNames()
        (0 until list.childCount).map { list.getChildAt(it) }
            .single { it.findViewById<TextView>(R.id.artist_picker_name).text == name }.performClick()
        page.settle()
    }

    // Choosing which artists to show

    @Test
    fun pickerArtistsAreMostVideosFirstThenAToZAndCapped() {
        assertEquals(listOf("Juno Park", "Mira Vale", "Arjun"), pickerArtists(busiest, 20).map { it.name })
        assertEquals(listOf("Juno Park"), pickerArtists(busiest, 1).map { it.name })
    }

    @Test
    fun pickerArtistsDropUnnamedAndVideolessOnes() {
        val list = listOf(
            PopinnArtist(id = null, name = "Ghost", videoCount = 3),
            PopinnArtist(id = "x", name = " ", videoCount = 3),
            PopinnArtist(id = "y", name = "Empty", videoCount = 0),
            PopinnArtist(id = "z", name = "Real", videoCount = 1),
        )
        assertEquals(listOf("Real"), pickerArtists(list, 20).map { it.name })
        assertTrue(pickerArtists(null, 20).isEmpty())
    }

    // The pill

    @Test
    fun thereIsOnePillNotARowOfArtists() {
        open()
        val group = page.view<com.google.android.material.chip.ChipGroup>(R.id.see_all_filters)
        assertEquals(1, group.childCount)
        assertEquals("Artist", pill().text.toString())
        assertFalse(pill().isChecked)
        assertEquals("Filter by artist", pill().closeIconContentDescription.toString())
        verify(api, never()).searchArtists(anyString(), anyInt())
    }

    @Test
    fun thePillOpensTheSheetWithTheBusiestArtists() {
        open()
        openSheet()
        assertEquals(listOf("Juno Park", "Mira Vale", "Arjun"), sheetNames())
        verify(api).searchArtists("", ArtistPickerSheet.BROWSE_FETCH)
        val row = sheet()!!.requireView().findViewById<RecyclerView>(R.id.artist_picker_list).getChildAt(0)
        assertEquals("12 videos", row.findViewById<TextView>(R.id.artist_picker_count).text.toString())
    }

    @Test
    fun typingAsksTheServerAfterAPauseForAtMostThirty() {
        open()
        openSheet()
        val find = sheet()!!.requireView().findViewById<EditText>(R.id.library_find)
        find.setText("mi")
        find.setText("mira")
        verify(api, never()).searchArtists("mi", ArtistPickerSheet.SEARCH_LIMIT)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ArtistPickerSheet.SEARCH_DELAY_MS + 50))
        page.settle()
        verify(api).searchArtists("mira", ArtistPickerSheet.SEARCH_LIMIT)
        verify(api, never()).searchArtists("mi", ArtistPickerSheet.SEARCH_LIMIT)
        assertEquals(listOf("Mira Vale"), sheetNames())
    }

    @Test
    fun aSearchWithNoArtistsSaysSo() {
        open()
        openSheet()
        sheet()!!.requireView().findViewById<EditText>(R.id.library_find).setText("zzz")
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ArtistPickerSheet.SEARCH_DELAY_MS + 50))
        page.settle()
        val message = sheet()!!.requireView().findViewById<TextView>(R.id.artist_picker_message)
        assertTrue(message.isShown)
        assertEquals("No artists match.", message.text.toString())
    }

    @Test
    fun pickingAnArtistNamesThePillAndReloadsTheirVideos() {
        open()
        openSheet()
        pick("Mira Vale")

        assertNull("the sheet closes", sheet()?.takeIf { it.isAdded && it.dialog?.isShowing == true })
        assertEquals("Mira Vale", pill().text.toString())
        assertTrue(pill().isChecked)
        assertEquals("Show all artists", pill().closeIconContentDescription.toString())
        assertEquals("a2", model().artistId)
        verify(api, atLeastOnce()).getVideos(eq("a2"), any(), anyString(), anyString(), anyInt(), anyInt())
        val adapter = page.view<RecyclerView>(R.id.see_all_list).adapter as com.cappielloantonio.tempo.ui.adapter.MusicVideoHorizontalAdapter
        assertEquals(1, adapter.loadedCount)
    }

    @Test
    fun theSheetTicksThePickedArtist() {
        open()
        openSheet()
        pick("Mira Vale")
        openSheet()
        val list = sheet()!!.requireView().findViewById<RecyclerView>(R.id.artist_picker_list)
        sheetNames()
        val ticked = (0 until list.childCount).map { list.getChildAt(it) }
            .filter { it.findViewById<View>(R.id.artist_picker_check).isShown }
            .map { it.findViewById<TextView>(R.id.artist_picker_name).text.toString() }
        assertEquals(listOf("Mira Vale"), ticked)
    }

    @Test
    fun theCrossGoesBackToEveryArtist() {
        open()
        openSheet()
        pick("Mira Vale")
        val close = Chip::class.java.getDeclaredMethod("performCloseIconClick")
        close.invoke(pill())
        page.settle()
        assertEquals("Artist", pill().text.toString())
        assertFalse(pill().isChecked)
        assertNull(model().artistId)
    }

    private fun <T> any(): T? = org.mockito.ArgumentMatchers.any()
}
