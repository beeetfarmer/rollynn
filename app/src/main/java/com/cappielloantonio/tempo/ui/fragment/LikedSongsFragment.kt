package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.HeaderLikedSongsBinding
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.util.LikedSongs
import com.cappielloantonio.tempo.util.LikedSort
import com.cappielloantonio.tempo.util.MappingUtil
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.util.DownloadUtil
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.viewmodel.LikedSongsViewModel
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar

/** Liked Songs: find, sort by when liked or A–Z, and unlike with an Undo. */
@OptIn(UnstableApi::class)
class LikedSongsFragment : SongPageFragment() {
    private var header: HeaderLikedSongsBinding? = null
    private val viewModel: LikedSongsViewModel by viewModels()
    private val sortChips = mapOf(
        R.id.liked_sort_added to LikedSort.ADDED,
        R.id.liked_sort_title to LikedSort.TITLE,
        R.id.liked_sort_artist to LikedSort.ARTIST,
    )

    /** The liked songs still showing, in the order shown: tapping one plays these. */
    private var visible = emptyList<Child>()

    override fun createHeader(inflater: LayoutInflater, parent: ViewGroup): View {
        val h = HeaderLikedSongsBinding.inflate(inflater, parent, false)
        header = h
        ImmersivePage.padBelowStatusBar(h.pageHeader)
        bindTopBar(h.pageTop.pageBack, h.pageTop.pageMore, R.string.liked_options, ::menu)
        h.pageActions.pagePlay.setOnClickListener { play(visible) }
        h.pageActions.pageShuffle.setOnClickListener { play(visible, shuffle = true) }
        h.likedDownload.setOnClickListener { downloadAll() }
        h.likedFind.doAfterTextChanged {
            h.likedFindClear.isVisible = !it.isNullOrEmpty()
            viewModel.query.value = it?.toString().orEmpty()
        }
        h.likedFindClear.setOnClickListener { h.likedFind.text = null }
        val sortIds = sortChips.entries.associate { (id, sort) -> sort to id }
        h.likedSorts.check(sortIds.getValue(viewModel.sort.value ?: LikedSort.ADDED))
        h.likedSorts.setOnCheckedStateChangeListener { _, ids -> ids.firstOrNull()?.let { sortChips[it] }?.let(viewModel::setSort) }
        // The tile's own colours, behind the header.
        val colors = intArrayOf(UIUtil.getThemeColor(requireContext(), com.google.android.material.R.attr.colorSurface),
            0xFFFF7A5C.toInt(), 0xFFFF5A45.toInt(), 0xFFC2185B.toInt(), 0xFFFF8A78.toInt())
        h.pageBlobs.setColors(colors, false)
        return h.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        songs.hearts = true
        ItemTouchHelper(SwipeToUnlike()).attachToRecyclerView(recycler)
        listOf(viewModel.songs, viewModel.query, viewModel.sort, viewModel.pendingIds, viewModel.downloadedIds)
            .forEach { it.observe(viewLifecycleOwner) { render() } }
        viewModel.load()
    }

    override fun onDestroyView() {
        header = null
        super.onDestroyView()
    }

    override fun queue() = visible

    private fun render() {
        val h = header ?: return
        val all = viewModel.songs.value
        val pending = viewModel.pendingIds.value.orEmpty()
        val liked = all?.filter { it.id !in pending }.orEmpty()
        h.likedCount.text = SearchSections.joined(
            PlaylistLibraryAdapter.songs(requireContext(), liked.size),
            LikedSongs.lastLiked(liked)?.let { getString(R.string.playlist_updated, PlaylistLibraryAdapter.ago(requireContext(), it)) },
        )
        val auto = Preferences.isStarredSyncEnabled()
        h.likedAutoDownload.isVisible = auto
        h.likedDownload.isVisible = !auto && liked.isNotEmpty() && !NetworkUtil.isServerUnreachable()
        h.pageActions.pagePlay.isEnabled = liked.isNotEmpty()
        h.pageActions.pageShuffle.isEnabled = liked.isNotEmpty()

        val query = viewModel.query.value.orEmpty()
        val rows = LikedSongs.rows(liked, query, viewModel.sort.value ?: LikedSort.ADDED, System.currentTimeMillis(),
            viewModel.downloadedIds.value.orEmpty(), ::getString)
        visible = rows.mapNotNull { (it as? SongRow.Track)?.song }
        songs.submitList(when {
            all == null -> emptyList()
            liked.isEmpty() -> listOf(SongRow.Message(R.string.liked_empty, R.string.liked_empty_hint))
            rows.isEmpty() -> listOf(SongRow.Message(R.string.liked_no_matches, R.string.liked_no_matches_hint))
            else -> rows
        })
    }

    override fun onHeart(row: SongRow.Track) = unlike(row.song)

    private fun unlike(song: Child) {
        viewModel.unlike(song)
        val view = view ?: return
        // Long enough to reach Undo with TalkBack.
        val spoken = requireContext().getSystemService<AccessibilityManager>()?.isTouchExplorationEnabled == true
        val bar = Snackbar.make(view, getString(R.string.liked_removed, song.title), if (spoken) 10_000 else 4_000)
            .setAction(R.string.playlist_undo) { viewModel.undo(song) }
            .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onDismissed(bar: Snackbar, event: Int) {
                    if (event != DISMISS_EVENT_ACTION) viewModel.commit(song)
                }
            })
        (activity as? MainActivity)?.let { bar.setAnchorView(it.bind.navigationDock.dockCard) }
        bar.show()
    }

    private fun menu(anchor: View) {
        val popup = android.widget.PopupMenu(requireContext(), anchor)
        popup.menu.add(0, 1, 0, R.string.playlist_play_next)
        popup.menu.add(0, 2, 0, R.string.playlist_add_to_queue)
        if (!NetworkUtil.isServerUnreachable()) popup.menu.add(0, 3, 0, R.string.liked_download)
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1, 2 -> if (visible.isNotEmpty()) MediaManager.enqueue(mediaBrowser, visible, it.itemId == 1)
                3 -> downloadAll()
            }
            true
        }
        popup.show()
    }

    private fun downloadAll() {
        val list = viewModel.songs.value.orEmpty().filter { it.id !in viewModel.downloadedIds.value.orEmpty() }
        if (list.isEmpty()) return
        if (Preferences.getDownloadDirectoryUri() == null) {
            DownloadUtil.getDownloadTracker(requireContext()).download(MappingUtil.mapDownloads(list), list.map(::Download))
        } else {
            list.forEach { com.cappielloantonio.tempo.util.ExternalAudioWriter.downloadToUserDirectory(requireContext(), it) }
        }
        PlaylistActions.snackbarOn(this, getString(R.string.liked_downloading, list.size))
    }

    /** Swiping a song left unlikes it, the same as its heart. */
    private inner class SwipeToUnlike : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
        override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

        override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder) =
            if (track(vh) != null) ItemTouchHelper.LEFT else 0

        override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
            track(vh)?.let { unlike(it.song) }
        }

        private fun track(vh: RecyclerView.ViewHolder): SongRow.Track? {
            val position = vh.bindingAdapterPosition
            if (vh.bindingAdapter !== songs || position == RecyclerView.NO_POSITION) return null
            return songs.currentList.getOrNull(position) as? SongRow.Track
        }
    }
}
