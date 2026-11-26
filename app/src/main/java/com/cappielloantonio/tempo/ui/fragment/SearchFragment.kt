package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSearchBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.model.RecentSearch
import com.cappielloantonio.tempo.popinn.PopinnClient
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.repository.AlbumRepository
import com.cappielloantonio.tempo.repository.ArtistRepository
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.activity.MusicVideoPlayerActivity
import com.cappielloantonio.tempo.ui.adapter.SearchResultsAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.MusicUtil
import com.cappielloantonio.tempo.util.MusicVideoUtil
import com.cappielloantonio.tempo.util.RecentSearches
import com.cappielloantonio.tempo.util.SearchFilter
import com.cappielloantonio.tempo.util.SearchItem
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.util.TopResult
import com.cappielloantonio.tempo.viewmodel.SearchViewModel
import com.cappielloantonio.tempo.viewmodel.SearchViewModel.Phase
import com.google.android.material.imageview.ShapeableImageView
import com.google.common.util.concurrent.ListenableFuture

/**
 * The Search tab. Before typing it shows recent searches and browse categories; results follow
 * the query as it is typed, as Top Results or one kind at a time picked with the pills.
 */
@UnstableApi
class SearchFragment : Fragment(), SearchResultsAdapter.Listener {

    private var _bind: FragmentSearchBinding? = null
    private val bind get() = _bind!!
    private lateinit var viewModel: SearchViewModel
    private lateinit var results: SearchResultsAdapter
    private lateinit var categories: CategoryAdapter
    private var mediaBrowser: ListenableFuture<MediaBrowser>? = null
    private var shownFilter: SearchFilter? = null
    private var voiceAvailable = false

    private val filterChips = mapOf(
        R.id.search_filter_top to SearchFilter.TOP,
        R.id.search_filter_songs to SearchFilter.SONGS,
        R.id.search_filter_artists to SearchFilter.ARTISTS,
        R.id.search_filter_albums to SearchFilter.ALBUMS,
        R.id.search_filter_videos to SearchFilter.VIDEOS,
    )

    private val voiceSearch = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank() && _bind != null) submit(spoken)
    }

    /** Back while typing or showing results does what Cancel does, rather than leaving the tab. */
    private val backToHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = cancel()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _bind = FragmentSearchBinding.inflate(inflater, container, false)
        viewModel = ViewModelProvider(this)[SearchViewModel::class.java]
        return bind.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        initField()
        initFilters()
        initResults()
        initHome()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToHome)

        viewModel.state.observe(viewLifecycleOwner, ::render)
        viewModel.recents.observe(viewLifecycleOwner, ::renderRecents)
        viewModel.categories.observe(viewLifecycleOwner) {
            categories.genres = it
            bind.searchCategorySector.visibility = if (it.isEmpty()) View.GONE else View.VISIBLE
        }
        viewModel.categoryArt.observe(viewLifecycleOwner) { categories.art = it }
        viewModel.loadRecents()
        viewModel.loadCategories()
    }

    override fun onStart() {
        super.onStart()
        mediaBrowser = MediaBrowser.Builder(requireContext(),
            SessionToken(requireContext(), ComponentName(requireContext(), MediaService::class.java))).buildAsync()
    }

    override fun onStop() {
        mediaBrowser?.let(MediaBrowser::releaseFuture)
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        shownFilter = null
        _bind = null
    }

    private fun initField() {
        val input = bind.searchInput
        input.setHint(if (PopinnClient.isConfigured()) R.string.search_hint_with_videos else R.string.search_hint)
        // Coming back from a result rebuilds the view; the query is still in the view model.
        input.setText(viewModel.query)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                viewModel.onQueryChanged(s.toString())
                updateChrome()
            }
        })
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            viewModel.searchNow(input.text.toString())
            hideKeyboard()
            true
        }
        input.setOnFocusChangeListener { _, _ -> updateChrome() }
        bind.searchClear.setOnClickListener {
            input.setText("")
            input.requestFocus()
            showKeyboard()
        }
        bind.searchCancel.setOnClickListener { cancel() }

        val recognise = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        voiceAvailable = recognise.resolveActivity(requireContext().packageManager) != null
        bind.searchVoice.setOnClickListener {
            voiceSearch.launch(recognise.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        }
        updateChrome()
    }

    /**
     * Cancel, clear and mic follow whether the field is in use. The title stays: folding it away
     * moved the field and the list under it out of step.
     */
    private fun updateChrome() {
        val b = _bind ?: return
        val typing = b.searchInput.hasFocus()
        val hasText = b.searchInput.text.isNotEmpty()
        b.searchCancel.visibility = if (typing || hasText) View.VISIBLE else View.GONE
        b.searchClear.visibility = if (hasText) View.VISIBLE else View.GONE
        b.searchVoice.visibility = if (!hasText && voiceAvailable) View.VISIBLE else View.GONE
        backToHome.isEnabled = typing || hasText
    }

    /** Empties the field and goes back to the Search home, keyboard down. */
    private fun cancel() {
        bind.searchInput.setText("")
        bind.searchInput.clearFocus()
        hideKeyboard()
        updateChrome()
    }

    /** Puts [query] in the field and searches for it now. */
    private fun submit(query: String) {
        bind.searchInput.setText(query)
        bind.searchInput.setSelection(bind.searchInput.length())
        viewModel.searchNow(query)
        hideKeyboard()
    }

    private fun initFilters() {
        // Music videos come from a Popinn server; without one there would never be any.
        bind.searchFilterVideos.visibility = if (PopinnClient.isConfigured()) View.VISIBLE else View.GONE
        bind.searchFilterGroup.setOnCheckedStateChangeListener { _, ids ->
            ids.firstOrNull()?.let(filterChips::get)?.let(viewModel::setFilter)
        }
    }

    private fun initResults() {
        results = SearchResultsAdapter(this)
        val layout = GridLayoutManager(requireContext(), SearchResultsAdapter.SPANS)
        layout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = results.spanSize(position)
        }
        bind.searchResults.layoutManager = layout
        bind.searchResults.adapter = results
        bind.searchResults.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && layout.findLastVisibleItemPosition() >= results.itemCount - LOAD_MORE_AHEAD) viewModel.loadMore()
            }
        })
        bind.searchRetry.setOnClickListener { viewModel.retry() }
    }

    private fun initHome() {
        bind.searchRecentClear.setOnClickListener { viewModel.clearRecents() }
        categories = CategoryAdapter { genre ->
            findNavController().navigate(R.id.songListPageFragment, Bundle().apply {
                putString(Constants.MEDIA_BY_GENRE, Constants.MEDIA_BY_GENRE)
                putParcelable(Constants.GENRE_OBJECT, genre)
            })
        }
        bind.searchCategoryGrid.layoutManager = GridLayoutManager(requireContext(), 2)
        bind.searchCategoryGrid.addItemDecoration(GridGap(dp(12)))
        bind.searchCategoryGrid.adapter = categories
    }

    private fun render(state: SearchViewModel.State) {
        val b = _bind ?: return
        val home = state.phase == Phase.HOME
        b.searchHome.visibility = if (home) View.VISIBLE else View.GONE
        b.searchFilters.visibility = if (home) View.GONE else View.VISIBLE
        filterChips.entries.first { it.value == state.filter }.key.let { if (b.searchFilterGroup.checkedChipId != it) b.searchFilterGroup.check(it) }
        if (home) {
            b.searchResults.visibility = View.GONE
            b.searchMessage.visibility = View.GONE
            // Null rather than empty, so the next results show at once instead of after a diff.
            results.submitList(null)
            shownFilter = null
            return
        }

        val items = when {
            state.phase == Phase.LOADING && state.results.isEmpty -> List(SKELETON_ROWS) { SearchItem.Skeleton }
            state.phase == Phase.EMPTY || state.phase == Phase.OFFLINE -> emptyList()
            else -> SearchSections.build(state.query, state.filter, state.results)
        }
        val filterChanged = shownFilter != null && shownFilter != state.filter
        shownFilter = state.filter
        // Changing the pill starts the new view from its top.
        results.submitList(items) { if (filterChanged) _bind?.searchResults?.scrollToPosition(0) }

        val message = when {
            state.phase == Phase.OFFLINE -> Pair(getString(R.string.search_offline_title), getString(R.string.search_offline_subtitle))
            state.phase == Phase.EMPTY || (state.phase == Phase.RESULTS && SearchSections.isEmpty(state.filter, state.results)) ->
                Pair(getString(R.string.search_no_results_title, state.query), getString(R.string.search_no_results_subtitle))
            else -> null
        }
        b.searchResults.visibility = if (message == null) View.VISIBLE else View.GONE
        b.searchMessage.visibility = if (message == null) View.GONE else View.VISIBLE
        b.searchMessageTitle.text = message?.first
        b.searchMessageSubtitle.text = message?.second
        b.searchRetry.visibility = if (state.phase == Phase.OFFLINE) View.VISIBLE else View.GONE
    }

    private fun renderRecents(recents: List<RecentSearch>) {
        val b = _bind ?: return
        val list = b.searchRecentList
        list.removeAllViews()
        b.searchRecentSector.visibility = if (recents.isEmpty()) View.GONE else View.VISIBLE
        for (recent in recents) {
            val item = RecentSearches.item(recent)
            if (recent.type != RecentSearch.TYPE_QUERY && item == null) continue
            val row = layoutInflater.inflate(R.layout.item_search_recent, list, false)
            val art = row.findViewById<ShapeableImageView>(R.id.search_recent_art)
            val queryIcon = row.findViewById<View>(R.id.search_recent_query_icon)
            val title = row.findViewById<TextView>(R.id.search_recent_title)
            val subtitle = row.findViewById<TextView>(R.id.search_recent_subtitle)
            art.visibility = if (item == null) View.GONE else View.VISIBLE
            queryIcon.visibility = if (item == null) View.VISIBLE else View.GONE
            when (item) {
                is ArtistID3 -> {
                    title.text = item.name
                    subtitle.setText(R.string.search_kind_artist)
                    load(art, item.coverArtId, CustomGlideRequest.ResourceType.Artist)
                }
                is AlbumID3 -> {
                    title.text = item.name
                    subtitle.text = SearchSections.joined(getString(R.string.search_kind_album), item.artist)
                    art.shapeAppearanceModel = art.shapeAppearanceModel.withCornerSize(dp(8).toFloat())
                    load(art, item.coverArtId, CustomGlideRequest.ResourceType.Album)
                }
                is PopinnVideo -> {
                    title.text = item.title
                    subtitle.text = SearchSections.joined(getString(R.string.search_kind_video), item.artistName)
                    art.layoutParams = art.layoutParams.apply { width = dp(80) }
                    art.shapeAppearanceModel = art.shapeAppearanceModel.withCornerSize(dp(8).toFloat())
                    MusicVideoUtil.loadThumbnail(art, item)
                }
                else -> {
                    title.text = recent.search
                    subtitle.setText(R.string.search_kind_query)
                }
            }
            row.contentDescription = SearchSections.joined(title.text.toString(), subtitle.text.toString())
            row.setOnClickListener {
                when (item) {
                    is ArtistID3 -> onArtist(item)
                    is AlbumID3 -> onAlbum(item)
                    is PopinnVideo -> onVideo(item)
                    else -> submit(recent.search)
                }
            }
            row.findViewById<View>(R.id.search_recent_remove).apply {
                contentDescription = getString(R.string.search_recent_remove_content_description, title.text)
                setOnClickListener { viewModel.removeRecent(recent) }
            }
            list.addView(row)
        }
    }

    // Result taps

    override fun onSeeAll(filter: SearchFilter) = viewModel.setFilter(filter)

    override fun onTopOpen(result: TopResult) = when (result) {
        is TopResult.Artist -> onArtist(result.artist)
        is TopResult.Album -> onAlbum(result.album)
        is TopResult.Song -> onSong(result.index)
        is TopResult.Video -> onVideo(result.video)
    }

    override fun onTopPlay(result: TopResult) {
        when (result) {
            is TopResult.Artist -> {
                rememberQuery()
                ArtistRepository().getRandomSong(result.artist, ARTIST_SHUFFLE_SIZE).observe(viewLifecycleOwner) { play(it, 0) }
            }
            is TopResult.Album -> {
                rememberQuery()
                AlbumRepository().getAlbumTracks(result.album.id).observe(viewLifecycleOwner) { play(it, 0) }
            }
            is TopResult.Song -> onSong(result.index)
            is TopResult.Video -> onVideo(result.video)
        }
    }

    override fun onSong(index: Int) {
        rememberQuery()
        play(viewModel.state.value?.results?.songs.orEmpty(), index)
    }

    override fun onSongMore(song: Child, index: Int) {
        findNavController().navigate(R.id.songBottomSheetDialog, songMenuArgs(song, index))
    }

    override fun onSongLongPress(song: Child, index: Int) =
        com.cappielloantonio.tempo.ui.menu.TrackQuickMenu.show(this, songMenuArgs(song, index))

    private fun songMenuArgs(song: Child, index: Int) = Bundle().apply {
        putParcelable(Constants.TRACK_OBJECT, song)
        putInt(Constants.ITEM_POSITION, index)
    }

    override fun onArtist(artist: ArtistID3) {
        viewModel.addRecent(RecentSearches.artist(artist, System.currentTimeMillis()))
        findNavController().navigate(R.id.artistPageFragment, Bundle().apply { putParcelable(Constants.ARTIST_OBJECT, artist) })
    }

    override fun onArtistMore(artist: ArtistID3) {
        findNavController().navigate(R.id.artistBottomSheetDialog, Bundle().apply { putParcelable(Constants.ARTIST_OBJECT, artist) })
    }

    override fun onAlbum(album: AlbumID3) {
        viewModel.addRecent(RecentSearches.album(album, System.currentTimeMillis()))
        findNavController().navigate(R.id.albumPageFragment, Bundle().apply { putParcelable(Constants.ALBUM_OBJECT, album) })
    }

    override fun onAlbumMore(album: AlbumID3) {
        findNavController().navigate(R.id.albumBottomSheetDialog, Bundle().apply { putParcelable(Constants.ALBUM_OBJECT, album) })
    }

    override fun onVideo(video: PopinnVideo) {
        viewModel.addRecent(RecentSearches.video(video, System.currentTimeMillis()))
        MusicVideoPlayerActivity.start(requireContext(), video)
    }

    /** Playing something from the results keeps the query in the recent searches. */
    private fun rememberQuery() {
        val query = viewModel.query
        if (query.isNotEmpty()) viewModel.addRecent(RecentSearches.query(query, System.currentTimeMillis()))
    }

    private fun play(songs: List<Child>?, index: Int) {
        if (songs.isNullOrEmpty() || index !in songs.indices) return
        MediaManager.startQueue(mediaBrowser, MusicUtil.limitPlayableMedia(songs, index), MusicUtil.getPlayableMediaPosition(songs, index))
        (activity as? MainActivity)?.setBottomSheetInPeek(true)
    }

    private fun showKeyboard() {
        requireContext().getSystemService(InputMethodManager::class.java)?.showSoftInput(bind.searchInput, 0)
    }

    private fun hideKeyboard() {
        requireContext().getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(bind.searchInput.windowToken, 0)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun load(view: ImageView, coverArtId: String?, type: CustomGlideRequest.ResourceType) =
        CustomGlideRequest.Builder.from(view.context, coverArtId, type).build().into(view)

    /** Browse categories: the server's genres as coloured tiles, each with a tilted cover. */
    private class CategoryAdapter(private val onClick: (Genre) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var genres: List<Genre> = emptyList()
            set(value) { field = value; notifyDataSetChanged() }
        var art: Map<String, String> = emptyMap()
            set(value) { field = value; notifyItemRangeChanged(0, itemCount) }

        override fun getItemCount() = genres.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_search_category, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val genre = genres[position]
            val view = holder.itemView
            val radius = 14 * view.resources.displayMetrics.density
            view.background = GradientDrawable().apply {
                cornerRadius = radius
                setColor(CATEGORY_COLOURS[position % CATEGORY_COLOURS.size])
            }
            view.clipToOutline = true
            view.findViewById<TextView>(R.id.search_category_name).text = genre.genre
            val cover = view.findViewById<ShapeableImageView>(R.id.search_category_art)
            val coverId = art[genre.genre]
            cover.visibility = if (coverId == null) View.INVISIBLE else View.VISIBLE
            if (coverId != null) {
                CustomGlideRequest.Builder.from(view.context, coverId, CustomGlideRequest.ResourceType.Album).build().into(cover)
            }
            view.contentDescription = genre.genre
            view.setOnClickListener { onClick(genre) }
        }
    }

    /** Even gaps between the tiles of a two-column grid. */
    private class GridGap(private val gap: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val position = parent.getChildAdapterPosition(view)
            val left = position % 2 == 0
            outRect.set(if (left) 0 else gap / 2, if (position >= 2) gap else 0, if (left) gap / 2 else 0, 0)
        }
    }

    companion object {
        private const val SKELETON_ROWS = 6
        private const val LOAD_MORE_AHEAD = 6
        private const val ARTIST_SHUFFLE_SIZE = 50

        /** Tile colours from the design, used in turn. */
        private val CATEGORY_COLOURS = intArrayOf(
            Color.parseColor("#D6336C"), Color.parseColor("#E8590C"), Color.parseColor("#5F3DC4"),
            Color.parseColor("#2B8A3E"), Color.parseColor("#1971C2"), Color.parseColor("#C2255C"),
            Color.parseColor("#B35A00"), Color.parseColor("#0B7285"),
        )
    }
}
