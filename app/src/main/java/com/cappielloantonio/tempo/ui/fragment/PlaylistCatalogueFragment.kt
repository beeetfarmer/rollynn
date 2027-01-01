package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.audiomuse.AudioMuseClient
import com.cappielloantonio.tempo.audiomuse.AudioMuseRepository
import com.cappielloantonio.tempo.databinding.FragmentPlaylistCatalogueBinding
import com.cappielloantonio.tempo.databinding.ItemPlaylistSearchBinding
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.ui.dialog.NameDialog
import com.cappielloantonio.tempo.ui.menu.FloatingMenu
import com.cappielloantonio.tempo.ui.menu.TopToast
import com.cappielloantonio.tempo.ui.view.SearchRoom
import com.cappielloantonio.tempo.util.PlaylistAdder
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistFilter
import com.cappielloantonio.tempo.util.PlaylistSort
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.google.common.util.concurrent.ListenableFuture

/** The Playlists tab: folders and playlists, filtered, sorted, as a list or a grid. */
@OptIn(UnstableApi::class)
class PlaylistCatalogueFragment : Fragment(), PlaylistLibraryAdapter.Listener {
    private var bind: FragmentPlaylistCatalogueBinding? = null
    private var search: ItemPlaylistSearchBinding? = null
    private var searchRoom: SearchRoom? = null
    private val viewModel: PlaylistLibraryViewModel by activityViewModels()
    private lateinit var adapter: PlaylistLibraryAdapter
    private lateinit var actions: PlaylistActions
    private var mediaBrowser: ListenableFuture<MediaBrowser>? = null
    private var aiPlaylistAvailable = false

    private val filterChips = mapOf(
        R.id.playlists_filter_all to PlaylistFilter.ALL,
        R.id.playlists_filter_folders to PlaylistFilter.FOLDERS,
        R.id.playlists_filter_playlists to PlaylistFilter.PLAYLISTS,
        R.id.playlists_filter_downloaded to PlaylistFilter.DOWNLOADED,
    )

    private val clearSearch = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            search?.playlistsSearchInput?.text = null
            hideKeyboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened from "Downloaded playlists" elsewhere: start on that filter.
        if (savedInstanceState == null && arguments?.getString(Constants.PLAYLIST_DOWNLOADED) != null) {
            viewModel.filter.value = PlaylistFilter.DOWNLOADED
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentPlaylistCatalogueBinding.inflate(inflater, container, false)
        bind = b
        actions = PlaylistActions(this, viewModel) { mediaBrowser }

        val layout = GridLayoutManager(requireContext(), 2)
        b.playlistsRecycler.layoutManager = layout
        // After the layout manager: inflating into the list asks it for layout params.
        val s = ItemPlaylistSearchBinding.inflate(inflater, b.playlistsRecycler, false)
        search = s
        searchRoom = SearchRoom(b.playlistsRecycler, s.root)
        adapter = PlaylistLibraryAdapter(this, s.root)
        layout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (adapter.isCell(position)) 1 else 2
        }
        b.playlistsRecycler.adapter = adapter
        b.playlistsRecycler.addItemDecoration(GridGaps(resources.displayMetrics.density))
        b.playlistsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        b.playlistsFilters.check(filterChips.entries.first { it.value == viewModel.filter.value }.key)
        b.playlistsFilters.setOnCheckedStateChangeListener { _, ids ->
            ids.firstOrNull()?.let { filterChips[it] }?.let { viewModel.filter.value = it }
        }
        s.playlistsSearchInput.doAfterTextChanged {
            s.playlistsSearchClear.isVisible = !it.isNullOrEmpty()
            clearSearch.isEnabled = !it.isNullOrEmpty()
            viewModel.query.value = it?.toString().orEmpty()
        }
        s.playlistsSearchClear.setOnClickListener { s.playlistsSearchInput.text = null }
        s.playlistsSearchInput.append(viewModel.query.value.orEmpty()) // leaves the cursor at the end
        b.playlistsNewButton.setOnClickListener { showNewMenu(it) }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, clearSearch)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.library.observe(viewLifecycleOwner) { render() }
        listOf(viewModel.filter, viewModel.sort, viewModel.query, viewModel.likedCount, viewModel.downloadedBytes)
            .forEach { it.observe(viewLifecycleOwner) { render() } }
        viewModel.grid.observe(viewLifecycleOwner) {
            adapter.grid = it
            render()
        }
        viewModel.refresh()

        // AI playlists are offered only while AudioMuse-AI answers.
        if (AudioMuseClient.isConfigured()) AudioMuseRepository.checkAvailable { aiPlaylistAvailable = it }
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
        bind = null
        search = null
        searchRoom = null
    }

    private fun render() {
        val library = viewModel.library.value // null while loading: the cards and the bar show already
        val filter = viewModel.filter.value ?: PlaylistFilter.ALL
        val sort = viewModel.sort.value ?: PlaylistSort.UPDATED
        val grid = viewModel.grid.value == true
        val query = viewModel.query.value.orEmpty()
        val content = library?.rows(filter, sort, query, withHeaders = !grid).orEmpty()
        // Made before the results shrink, and given up only once the whole list is back.
        if (query.isNotBlank()) searchRoom?.set(true)
        adapter.submitList(buildList {
            // Kept while searching too, so the bar below them doesn't move as you type.
            if (filter == PlaylistFilter.ALL) {
                add(LibraryRow.Tiles(viewModel.likedCount.value, library?.downloadedIds?.size, viewModel.downloadedBytes.value ?: 0))
            }
            add(LibraryRow.Search)
            add(LibraryRow.Controls(sort, grid))
            addAll(content)
            if (library != null && content.isEmpty()) add(LibraryRow.Empty(emptyHint(filter, query, library.offline)))
        }) { searchRoom?.set(!viewModel.query.value.isNullOrBlank()) }
    }

    private fun emptyHint(filter: PlaylistFilter, query: String, offline: Boolean) = when {
        query.isNotBlank() -> R.string.playlist_empty_search
        filter == PlaylistFilter.DOWNLOADED || offline -> R.string.playlist_empty_downloaded
        filter == PlaylistFilter.FOLDERS -> R.string.playlist_empty_folders
        else -> R.string.playlist_empty_playlists
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        bind?.let { imm.hideSoftInputFromWindow(it.root.windowToken, 0) }
    }

    private fun showNewMenu(anchor: View) {
        val menu = FloatingMenu(anchor)
        if (!NetworkUtil.isServerUnreachable()) menu.add(R.string.playlist_new_playlist, R.drawable.ic_menu_playlist_add) { newPlaylist() }
        menu.add(R.string.playlist_new_folder, R.drawable.ic_menu_folder) { actions.newFolder(null) }
        if (aiPlaylistAvailable) menu.add(R.string.playlist_create_ai, R.drawable.ic_menu_radio) {
            findNavController().navigate(R.id.action_playlistCatalogueFragment_to_aiPlaylistFragment)
        }
        menu.show()
    }

    /** Asks for a name, makes the empty playlist and opens it. */
    private fun newPlaylist() = NameDialog.newPlaylist(parentFragmentManager) { name, isPublic ->
        PlaylistAdder.add(emptyList(), emptyList(), listOf(name), false, isPublic) { outcome ->
            val id = outcome.added.firstOrNull()?.playlistId
            if (id == null) {
                val reason = outcome.failed.firstOrNull()?.second
                TopToast.show(requireActivity(), reason ?: getString(R.string.playlist_create_failed))
                return@add
            }
            if (!isAdded) return@add
            val playlist = Playlist(id, name, 0, 0, null).apply { owner = Preferences.getUser() }
            findNavController().navigate(R.id.playlistPageFragment, bundleOf(Constants.PLAYLIST_OBJECT to playlist, "is_offline" to false))
        }
    }

    // Adapter

    override fun onPlaylist(row: LibraryRow.Item) {
        hideKeyboard()
        findNavController().navigate(R.id.playlistPageFragment,
            bundleOf(Constants.PLAYLIST_OBJECT to row.playlist, "is_offline" to false))
    }

    override fun onPlaylistMore(row: LibraryRow.Item, anchor: View) = actions.playlistMenu(row)

    override fun onFolder(row: LibraryRow.Folder) {
        hideKeyboard()
        findNavController().navigate(R.id.playlistFolderFragment, bundleOf(Constants.PLAYLIST_FOLDER_ID to row.folder.id))
    }

    override fun onFolderMore(row: LibraryRow.Folder, anchor: View) = actions.folderMenu(row.folder)

    override fun onLiked() {
        hideKeyboard()
        findNavController().navigate(R.id.likedSongsFragment)
    }

    override fun onDownloads() {
        bind?.playlistsFilters?.check(R.id.playlists_filter_downloaded)
    }

    override fun onSort(anchor: View) {
        val menu = FloatingMenu(anchor)
        val current = viewModel.sort.value
        PlaylistSort.values().forEach { sort -> menu.add(sort.label, checked = sort == current) { viewModel.setSort(sort) } }
        menu.show()
    }

    override fun onLayout(grid: Boolean) {
        hideKeyboard() // every row is laid out afresh, which takes the focus off the search bar
        viewModel.setGrid(grid)
    }

    /** The grid's 20 dp side padding and 16 dp column gap; list rows carry their own padding. */
    private inner class GridGaps(density: Float) : RecyclerView.ItemDecoration() {
        private val side = (20 * density).toInt()
        private val half = (8 * density).toInt()

        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val position = parent.getChildAdapterPosition(view)
            if (position == RecyclerView.NO_POSITION || !adapter.isCell(position)) return
            val column = (view.layoutParams as GridLayoutManager.LayoutParams).spanIndex
            outRect.left = if (column == 0) side else half
            outRect.right = if (column == 0) half else side
        }
    }
}
