package com.cappielloantonio.tempo.viewmodel

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.model.RecentSearch
import com.cappielloantonio.tempo.popinn.PopinnRepository
import com.cappielloantonio.tempo.repository.GenreRepository
import com.cappielloantonio.tempo.repository.SearchingRepository
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.subsonic.models.SearchResult3
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.util.RecentSearches
import com.cappielloantonio.tempo.util.SearchFilter
import com.cappielloantonio.tempo.util.SearchResults
import com.cappielloantonio.tempo.util.SearchSections
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import kotlin.random.Random

/**
 * The Search tab: results follow the query as it is typed, a moment after typing stops, and a
 * reply for an older query is dropped. Scoped to the fragment, so leaving the tab starts fresh
 * while coming back from a result keeps everything.
 */
class SearchViewModel(application: Application) : AndroidViewModel(application) {

    enum class Phase { HOME, LOADING, RESULTS, EMPTY, OFFLINE }

    data class State(
        val query: String = "",
        val phase: Phase = Phase.HOME,
        val filter: SearchFilter = SearchFilter.TOP,
        val results: SearchResults = SearchResults(),
    )

    private val searching = SearchingRepository()
    private val popinn = PopinnRepository()
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableLiveData(State())
    val state: LiveData<State> = _state
    private val current get() = _state.value!!

    private val _recents = MutableLiveData<List<RecentSearch>>(emptyList())
    val recents: LiveData<List<RecentSearch>> = _recents
    private var recentLoads = 0
    private val recentEdits = mutableListOf<(List<RecentSearch>) -> List<RecentSearch>>()

    private val _categories = MutableLiveData<List<Genre>>(emptyList())
    val categories: LiveData<List<Genre>> = _categories

    /** A cover from each category, by genre name, filled in as they arrive. */
    private val _categoryArt = MutableLiveData<Map<String, String>>(emptyMap())
    val categoryArt: LiveData<Map<String, String>> = _categoryArt

    /** Bumped for every new query, so replies for older ones are ignored. */
    private var generation = 0
    private var pending: Runnable? = null
    private var subsonicDone = false
    private var videosDone = false
    private var loadingMore = false
    private val hasMore = mutableMapOf<SearchFilter, Boolean>()
    private var categoriesRequested = false

    val query get() = current.query

    /** Follows the search field. An empty query goes back to the Search home. */
    fun onQueryChanged(text: String) {
        val query = text.trim()
        if (query == current.query) return
        cancelPending()
        generation++
        if (query.isEmpty()) {
            _state.value = State()
            return
        }
        _state.value = current.copy(query = query, phase = Phase.LOADING)
        val gen = generation
        pending = Runnable { run(gen, query) }.also { main.postDelayed(it, DEBOUNCE_MS) }
    }

    /** Searches straight away, as when the keyboard's search key is pressed. */
    fun searchNow(text: String) {
        val query = text.trim()
        if (query.isEmpty()) return
        addRecent(RecentSearches.query(query, now()))
        if (query == current.query && pending == null && current.phase != Phase.LOADING) return
        cancelPending()
        generation++
        _state.value = current.copy(query = query, phase = Phase.LOADING)
        run(generation, query)
    }

    /** Runs the current query again, as after the server couldn't be reached. */
    fun retry() {
        val query = current.query
        if (query.isEmpty()) return
        cancelPending()
        generation++
        _state.value = current.copy(phase = Phase.LOADING)
        run(generation, query)
    }

    fun setFilter(filter: SearchFilter) {
        if (filter != current.filter) _state.value = current.copy(filter = filter)
    }

    private fun run(gen: Int, query: String) {
        pending = null
        subsonicDone = false
        videosDone = false
        loadingMore = false
        hasMore.clear()
        var fresh = true
        // The first reply replaces the last query's results; until then they stay on screen.
        fun results() = if (fresh) SearchResults().also { fresh = false } else current.results

        once(searching.search3(query)) { result ->
            if (gen != generation) return@once
            val songs = result?.songs.orEmpty()
            val artists = result?.artists.orEmpty()
            val albums = result?.albums.orEmpty()
            hasMore[SearchFilter.SONGS] = songs.size >= FIRST_PAGE
            hasMore[SearchFilter.ARTISTS] = artists.size >= FIRST_PAGE
            hasMore[SearchFilter.ALBUMS] = albums.size >= FIRST_PAGE
            subsonicDone = true
            publish(results().copy(songs = songs, artists = artists, albums = albums))
        }
        // Music videos come from the Popinn server; it answers empty when there is none.
        once(popinn.searchVideos(query, FIRST_PAGE)) { result ->
            if (gen != generation) return@once
            videosDone = true
            publish(results().copy(videos = result?.videos.orEmpty()))
        }
    }

    private fun publish(results: SearchResults) {
        val phase = when {
            !results.isEmpty && subsonicDone -> Phase.RESULTS
            !subsonicDone || !videosDone -> Phase.LOADING
            NetworkUtil.isServerUnreachable() -> Phase.OFFLINE
            else -> Phase.EMPTY
        }
        _state.value = current.copy(phase = phase, results = results)
    }

    /** Fetches the next page for the filtered view when the list nears its end. */
    fun loadMore() {
        val filter = current.filter
        if (loadingMore || hasMore[filter] != true) return
        val results = current.results
        val gen = generation
        loadingMore = true
        val page = when (filter) {
            SearchFilter.SONGS -> searching.search3Page(current.query, results.songs.size, 0, 0, PAGE, 0, 0)
            SearchFilter.ALBUMS -> searching.search3Page(current.query, 0, results.albums.size, 0, 0, PAGE, 0)
            SearchFilter.ARTISTS -> searching.search3Page(current.query, 0, 0, results.artists.size, 0, 0, PAGE)
            else -> return run { loadingMore = false }
        }
        once(page) { result: SearchResult3? ->
            if (gen != generation) return@once
            loadingMore = false
            val r = current.results
            val next = when (filter) {
                SearchFilter.SONGS -> result?.songs.orEmpty().also { hasMore[filter] = it.size >= PAGE }
                    .let { more -> r.copy(songs = (r.songs + more).distinctBy { it.id }) }
                SearchFilter.ALBUMS -> result?.albums.orEmpty().also { hasMore[filter] = it.size >= PAGE }
                    .let { more -> r.copy(albums = (r.albums + more).distinctBy { it.id }) }
                else -> result?.artists.orEmpty().also { hasMore[filter] = it.size >= PAGE }
                    .let { more -> r.copy(artists = (r.artists + more).distinctBy { it.id }) }
            }
            _state.value = current.copy(results = next)
        }
    }

    /** What was read may be older than edits made while it loaded, so those are applied again. */
    fun loadRecents() {
        if (recentLoads++ == 0) recentEdits.clear()
        once(searching.recent) { saved ->
            recentLoads--
            _recents.value = recentEdits.fold(saved.orEmpty()) { list, edit -> edit(list) }
        }
    }

    private fun editRecents(edit: (List<RecentSearch>) -> List<RecentSearch>) {
        if (recentLoads > 0) recentEdits += edit
        _recents.value = edit(_recents.value.orEmpty())
    }

    /** Puts [recent] at the top of the recent searches, replacing an older copy. */
    fun addRecent(recent: RecentSearch) {
        searching.insert(recent)
        editRecents { old ->
            val list = (listOf(recent) + old.filter { it.search != recent.search }).take(SearchingRepository.MAX_RECENTS)
            if (Preferences.isSearchSortingChronologicallyEnabled()) list else list.sortedByDescending { it.search }
        }
    }

    fun removeRecent(recent: RecentSearch) {
        searching.delete(recent.search)
        editRecents { old -> old.filter { it.search != recent.search } }
    }

    fun clearRecents() {
        searching.clearRecent()
        editRecents { emptyList() }
    }

    /**
     * The browse categories: a random pick of the server's genres, each with a cover from it. The
     * view model lives as long as the tab, so the pick changes each time the tab is opened but
     * stays while coming back from a result.
     */
    fun loadCategories() {
        if (categoriesRequested) return
        categoriesRequested = true
        once(GenreRepository().getGenres(false, -1)) { genres ->
            val top = SearchSections.pickCategories(genres.orEmpty(), CATEGORY_COUNT, Random.Default)
            _categories.value = top
            top.forEach { loadCategoryArt(it.genre!!) }
        }
    }

    private fun loadCategoryArt(genre: String) {
        App.getSubsonicClientInstance(false).albumSongListClient.getSongsByGenre(genre, 1, 0)
            .enqueue(object : Callback<ApiResponse> {
                override fun onResponse(call: Call<ApiResponse>, response: Response<ApiResponse>) {
                    val cover = response.body()?.subsonicResponse?.songsByGenre?.songs?.firstOrNull()?.coverArtId ?: return
                    _categoryArt.value = _categoryArt.value.orEmpty() + (genre to cover)
                }

                override fun onFailure(call: Call<ApiResponse>, t: Throwable) {}
            })
    }

    private fun cancelPending() {
        pending?.let(main::removeCallbacks)
        pending = null
    }

    override fun onCleared() {
        cancelPending()
        generation++
    }

    private fun now() = System.currentTimeMillis()

    /** Takes the first value [data] gives, then stops listening. */
    private fun <T> once(data: LiveData<T>, block: (T?) -> Unit) {
        data.observeForever(object : Observer<T> {
            override fun onChanged(value: T) {
                data.removeObserver(this)
                block(value)
            }
        })
    }

    companion object {
        const val DEBOUNCE_MS = 300L
        /** What the first search asks for of each kind, as before the redesign. */
        const val FIRST_PAGE = 20
        const val PAGE = 25
        const val CATEGORY_COUNT = 8
    }
}
