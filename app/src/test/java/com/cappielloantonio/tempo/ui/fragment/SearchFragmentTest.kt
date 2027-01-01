package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.SearchResultsAdapter
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.RecentSearches
import com.cappielloantonio.tempo.util.SearchFilter
import com.cappielloantonio.tempo.util.SearchItem
import com.cappielloantonio.tempo.util.TopResult
import com.cappielloantonio.tempo.viewmodel.SearchViewModel
import com.google.android.material.chip.ChipGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.Duration

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class SearchFragmentTest {

    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private val client get() = AppTestEnv.subsonic.searchingClient

    @Before
    fun setUp() {
        AppTestEnv.install()
        // No media service here; left to connect, Media3 fails on Robolectric's null component.
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        // Starting up without a server marks it unreachable, which searches downloads instead.
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
        `when`(client.search3("abba", 20, 20, 20)).thenAnswerOk(ABBA)
        `when`(client.search3("nothing", 20, 20, 20)).thenAnswerOk("""{"status":"ok","searchResult3":{}}""")
        openSearch()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun openSearch() {
        activity.navController.navigate(R.id.searchFragment)
        idle()
    }

    private fun fragment(): SearchFragment {
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return host.childFragmentManager.primaryNavigationFragment as SearchFragment
    }

    private fun <T : View> view(id: Int): T = fragment().requireView().findViewById(id)
    private val input get() = view<EditText>(R.id.search_input)
    private val results get() = view<RecyclerView>(R.id.search_results)
    private val items get() = (results.adapter as SearchResultsAdapter).currentList
    private val viewModel get() = fragment().let { androidx.lifecycle.ViewModelProvider(it)[SearchViewModel::class.java] }

    private fun type(text: String) {
        input.requestFocus()
        input.setText(text)
    }

    /** Lets the debounce run out and the replies arrive. */
    private fun settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SearchViewModel.DEBOUNCE_MS))
        AppTestEnv.settle()
    }

    private fun visible(id: Int) = view<View>(id).visibility == View.VISIBLE

    /** The list diffs on a background thread, so its rows land a moment after the state. */
    private fun awaitItems(what: String, check: (List<SearchItem>) -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!check(items)) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("$what, but the list is $items")
            Thread.sleep(5)
            idle()
        }
    }

    @Test
    fun aNewTabShowsTheSearchHomeWithItsTitle() {
        assertTrue(visible(R.id.search_home))
        assertTrue(visible(R.id.search_title))
        assertFalse(visible(R.id.search_results))
        assertFalse(visible(R.id.search_filters))
        assertFalse(visible(R.id.search_cancel))
    }

    @Test
    fun typingSearchesOnceAfterAPause() {
        type("ab")
        type("abb")
        type("abba")
        assertEquals(SearchViewModel.Phase.LOADING, viewModel.state.value!!.phase)
        verify(client, never()).search3(anyString(), anyInt(), anyInt(), anyInt())
        settle()

        verify(client, never()).search3("ab", 20, 20, 20)
        verify(client, never()).search3("abb", 20, 20, 20)
        verify(client, times(1)).search3("abba", 20, 20, 20)
    }

    @Test
    fun whileWaitingSkeletonRowsShow() {
        type("abba")

        assertTrue(visible(R.id.search_results))
        assertTrue(items.isNotEmpty() && items.all { it === SearchItem.Skeleton })
    }

    @Test
    fun resultsOpenOnTopResultsWithTheBestMatchFirst() {
        type("abba")
        settle()

        assertTrue(visible(R.id.search_filters))
        assertEquals(R.id.search_filter_top, view<ChipGroup>(R.id.search_filter_group).checkedChipId)
        val top = items.filterIsInstance<SearchItem.Top>().single().result
        assertEquals("ABBA", (top as TopResult.Artist).artist.name)
        assertEquals(1, items.filterIsInstance<SearchItem.Artists>().size)
        assertEquals(1, items.filterIsInstance<SearchItem.Albums>().size)
        assertEquals(listOf("Waterloo"), items.filterIsInstance<SearchItem.Song>().map { it.song.title })
        assertTrue("explicit flag read from the server", items.filterIsInstance<SearchItem.Song>().single().song.isExplicit)
    }

    @Test
    fun aPillShowsOneKindAndKeepsTheQuery() {
        type("abba")
        settle()

        view<View>(R.id.search_filter_albums).performClick()
        idle()

        assertEquals(SearchFilter.ALBUMS, viewModel.state.value!!.filter)
        awaitItems("only albums") { it.isNotEmpty() && it.all { i -> i is SearchItem.AlbumTile } }
        assertEquals("abba", input.text.toString())
        verify(client, times(1)).search3("abba", 20, 20, 20)
    }

    @Test
    fun seeAllPicksTheMatchingPill() {
        type("abba")
        settle()

        fragment().onSeeAll(SearchFilter.ARTISTS)
        idle()

        assertEquals(R.id.search_filter_artists, view<ChipGroup>(R.id.search_filter_group).checkedChipId)
        awaitItems("only artists") { it.isNotEmpty() && it.all { i -> i is SearchItem.ArtistRow } }
    }

    @Test
    fun aFullPageLoadsMoreOnRequest() {
        `when`(client.search3("many", 20, 20, 20)).thenAnswerOk(songs(0, 20))
        `when`(client.search3("many", 25, 20, 0, 0, 0, 0)).thenAnswerOk(songs(20, 3))
        type("many")
        settle()
        fragment().onSeeAll(SearchFilter.SONGS)
        idle()

        viewModel.loadMore()
        AppTestEnv.settle()
        viewModel.loadMore()
        AppTestEnv.settle()

        awaitItems("all 23 songs") { it.filterIsInstance<SearchItem.Song>().size == 23 }
        verify(client, times(1)).search3(anyString(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt())
    }

    @Test
    fun aShortListDoesNotLoadMore() {
        type("abba")
        settle()
        fragment().onSeeAll(SearchFilter.SONGS)

        viewModel.loadMore()
        AppTestEnv.settle()

        verify(client, never()).search3(anyString(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt())
    }

    @Test
    fun nothingFoundSaysSo() {
        type("nothing")
        settle()

        assertTrue(visible(R.id.search_message))
        assertFalse(visible(R.id.search_results))
        assertEquals("No results for “nothing”", view<TextView>(R.id.search_message_title).text.toString())
        assertFalse(visible(R.id.search_retry))
    }

    @Test
    fun anUnreachableServerOffersRetry() {
        NetworkUtil.setServerReachable(false)
        type("abba")
        settle()

        assertTrue(visible(R.id.search_retry))
        NetworkUtil.setServerReachable(true)
        view<View>(R.id.search_retry).performClick()
        AppTestEnv.settle()

        assertTrue(visible(R.id.search_results))
        assertFalse(visible(R.id.search_message))
    }

    @Test
    fun typingKeepsTheTitleInPlaceAndShowsCancel() {
        val fieldTop = view<View>(R.id.search_field).top
        input.requestFocus()
        type("abba")
        settle()

        // Nothing above the field changes, so it and the list under it don't jump.
        assertTrue(visible(R.id.search_title))
        assertEquals(fieldTop, view<View>(R.id.search_field).top)
        assertTrue(visible(R.id.search_cancel))
    }

    @Test
    fun albumsAndVideosSitTwoToARowAndEverythingElseSpansTheList() {
        val adapter = SearchResultsAdapter(fragment())
        val album = com.cappielloantonio.tempo.subsonic.models.AlbumID3(id = "1")
        val video = com.cappielloantonio.tempo.popinn.PopinnVideo(id = "2")
        adapter.submitList(listOf(SearchItem.Header(R.string.search_title_song, null), SearchItem.AlbumTile(album), SearchItem.VideoTile(video), SearchItem.Skeleton))

        assertEquals(listOf(2, 1, 1, 2), (0 until 4).map(adapter::spanSize))
    }

    @Test
    fun clearEmptiesTheFieldAndGoesHomeKeepingFocus() {
        type("abba")
        settle()

        view<View>(R.id.search_clear).performClick()
        idle()

        assertEquals("", input.text.toString())
        assertTrue(input.hasFocus())
        assertTrue(visible(R.id.search_home))
        assertFalse(visible(R.id.search_clear))
    }

    @Test
    fun cancelGoesHomeAndBringsTheTitleBack() {
        type("abba")
        settle()

        view<View>(R.id.search_cancel).performClick()
        idle()

        assertEquals("", input.text.toString())
        assertFalse(input.hasFocus())
        assertTrue(visible(R.id.search_home))
        assertTrue(visible(R.id.search_title))
    }

    @Test
    fun backWhileSearchingGoesHomeInsteadOfLeaving() {
        type("abba")
        settle()

        activity.onBackPressedDispatcher.onBackPressed()
        idle()

        assertEquals(R.id.searchFragment, activity.navController.currentDestination?.id)
        assertTrue(visible(R.id.search_home))
    }

    @Test
    fun comingBackFromAResultKeepsTheSearchWithoutFetchingAgain() {
        type("abba")
        settle()
        fragment().onSeeAll(SearchFilter.ALBUMS)
        idle()

        activity.navController.navigate(R.id.settingsFragment)
        idle()
        activity.navController.popBackStack()
        idle()

        assertEquals("abba", input.text.toString())
        assertEquals(SearchFilter.ALBUMS, viewModel.state.value!!.filter)
        awaitItems("the albums again") { it.isNotEmpty() && it.all { i -> i is SearchItem.AlbumTile } }
        verify(client, times(1)).search3("abba", 20, 20, 20)
    }

    @Test
    fun leavingTheTabAndOpeningItAgainStartsFresh() {
        type("abba")
        settle()
        activity.navController.popBackStack()
        idle()

        openSearch()

        assertEquals("", input.text.toString())
        assertTrue(visible(R.id.search_home))
    }

    @Test
    fun aSearchedQueryIsRememberedAndCanBeRemoved() {
        type("abba")
        input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)
        AppTestEnv.settle()
        view<View>(R.id.search_cancel).performClick()
        idle()

        val recent = view<android.view.ViewGroup>(R.id.search_recent_list)
        assertTrue(visible(R.id.search_recent_sector))
        assertEquals("abba", recent.getChildAt(0).findViewById<TextView>(R.id.search_recent_title).text.toString())

        recent.getChildAt(0).findViewById<View>(R.id.search_recent_remove).performClick()
        AppTestEnv.settle()

        assertFalse(visible(R.id.search_recent_sector))
        viewModel.loadRecents()
        AppTestEnv.settle()
        assertFalse("removed from the database too", visible(R.id.search_recent_sector))
    }

    @Test
    fun tappingARecentQuerySearchesForIt() {
        type("abba")
        input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)
        AppTestEnv.settle()
        view<View>(R.id.search_cancel).performClick()
        idle()

        view<android.view.ViewGroup>(R.id.search_recent_list).getChildAt(0).performClick()
        AppTestEnv.settle()

        assertEquals("abba", input.text.toString())
        awaitItems("its results") { it.any { i -> i is SearchItem.Top } }
    }

    /** Leaves a load of the saved recents read but not yet delivered, as when it is slow. */
    private fun startSlowRecentsLoad() {
        AppTestEnv.settle()
        viewModel.loadRecents()
        AppTestEnv.awaitThreads()
    }

    private fun recentQueries() = viewModel.recents.value!!.map { it.search }

    private fun remember(query: String, at: Long) = viewModel.addRecent(RecentSearches.query(query, at))

    @Test
    fun aSearchMadeWhileTheRecentsLoadIsKeptWithTheOlderOnes() {
        remember("queen", 1)
        startSlowRecentsLoad()

        remember("abba", 2)
        AppTestEnv.settle()

        assertEquals(listOf("queen", "abba"), recentQueries())
        assertEquals(2, view<android.view.ViewGroup>(R.id.search_recent_list).childCount)
    }

    @Test
    fun aRecentRemovedWhileTheRecentsLoadStaysRemoved() {
        remember("queen", 1)
        remember("abba", 2)
        startSlowRecentsLoad()

        viewModel.removeRecent(viewModel.recents.value!!.first { it.search == "queen" })
        AppTestEnv.settle()

        assertEquals(listOf("abba"), recentQueries())
    }

    @Test
    fun recentsClearedWhileTheyLoadStayCleared() {
        remember("queen", 1)
        startSlowRecentsLoad()

        viewModel.clearRecents()
        AppTestEnv.settle()

        assertEquals(emptyList<String>(), recentQueries())
    }

    @Test
    fun anOpenedArtistIsRememberedAndClearRemovesEverything() {
        type("abba")
        settle()
        val artist = (items.filterIsInstance<SearchItem.Top>().single().result as TopResult.Artist).artist

        fragment().onArtist(artist)
        AppTestEnv.settle()
        activity.navController.popBackStack()
        idle()
        view<View>(R.id.search_cancel).performClick()
        idle()

        val row = view<android.view.ViewGroup>(R.id.search_recent_list).getChildAt(0)
        assertEquals("ABBA", row.findViewById<TextView>(R.id.search_recent_title).text.toString())
        assertEquals("Artist", row.findViewById<TextView>(R.id.search_recent_subtitle).text.toString())

        view<View>(R.id.search_recent_clear).performClick()
        AppTestEnv.settle()
        viewModel.loadRecents()
        AppTestEnv.settle()

        assertFalse(visible(R.id.search_recent_sector))
    }

    private companion object {
        val ABBA = """{"status":"ok","searchResult3":{
            "artist":[{"id":"ar1","name":"ABBA","albumCount":9}],
            "album":[{"id":"al1","name":"Arrival","artist":"ABBA","year":1976}],
            "song":[{"id":"s1","title":"Waterloo","artist":"ABBA","album":"Waterloo","explicitStatus":"explicit"}]}}"""

        fun songs(from: Int, count: Int): String {
            val list = (from until from + count).joinToString(",") { """{"id":"s$it","title":"Song $it","artist":"A"}""" }
            return """{"status":"ok","searchResult3":{"song":[$list]}}"""
        }
    }
}
