package com.cappielloantonio.tempo.ui.fragment

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import com.cappielloantonio.tempo.ui.menu.FloatingMenu
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.findNavController
import androidx.palette.graphics.Palette
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.databinding.HeaderPlaylistDetailBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.repository.PlaylistRepository
import com.cappielloantonio.tempo.service.PlaylistSyncWorker
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.view.SearchRoom
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.DownloadUtil
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.LyricsPalette
import com.cappielloantonio.tempo.util.MappingUtil
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistDetail
import com.cappielloantonio.tempo.util.PlaylistDownload
import com.cappielloantonio.tempo.util.PlaylistSongSort
import com.cappielloantonio.tempo.util.PlaylistTracks
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.cappielloantonio.tempo.viewmodel.PlaylistPageViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * An opened playlist: cover, owner and details over its own colours, download / add / share /
 * edit, Play and Shuffle, the songs with the one playing highlighted, then suggestions to add.
 */
@OptIn(UnstableApi::class)
class PlaylistPageFragment : SongPageFragment() {
    private var header: HeaderPlaylistDetailBinding? = null
    private val viewModel: PlaylistPageViewModel by viewModels()
    private val library: PlaylistLibraryViewModel by activityViewModels()
    private lateinit var actions: PlaylistActions
    private val main = Handler(Looper.getMainLooper())

    private val playlist: Playlist get() = viewModel.playlist
    private var tracks = emptyList<Child>()
    private var downloaded = emptySet<String>()
    private var download: PlaylistDownload = PlaylistDownload.None
    private var sort = PlaylistSongSort.DEFAULT
    private var query = ""
    private var searchRoom: SearchRoom? = null
    /** The search bar was tapped, and the list not dragged since. */
    private var finding = false
    private var recommendations = emptyList<Child>()
    private val added = LinkedHashSet<String>()
    private var paletteCover: String? = null
    private var left = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.setPlaylist(requireArguments().getParcelable(Constants.PLAYLIST_OBJECT))
    }

    override fun createHeader(inflater: LayoutInflater, parent: ViewGroup): View {
        val h = HeaderPlaylistDetailBinding.inflate(inflater, parent, false)
        header = h
        actions = PlaylistActions(this, library) { mediaBrowser }
        ImmersivePage.padBelowStatusBar(h.pageHeader)
        bindTopBar(h.pageTop.pageBack, h.pageTop.pageMore, R.string.playlist_options) { menu(it) }
        h.pageActions.pagePlay.setOnClickListener { play(visible()) }
        h.pageActions.pageShuffle.setOnClickListener { play(visible(), shuffle = true) }
        h.playlistDownload.setOnClickListener { onDownload() }
        h.playlistShare.setOnClickListener { actions.share(playlist) }
        // Most of the screen's width, as in the design, but not huge on a tablet.
        val metrics = resources.displayMetrics
        val side = minOf((metrics.widthPixels * 0.62f).toInt(), (300 * metrics.density).toInt())
        h.playlistCover.layoutParams = h.playlistCover.layoutParams.apply { width = side; height = side }
        h.playlistDescription.setOnClickListener {
            // "more": the whole description.
            h.playlistDescription.maxLines = if (h.playlistDescription.maxLines == 3) Int.MAX_VALUE else 3
        }
        // The page's view is made again on coming back to it, still filtered.
        h.playlistFind.append(query) // leaves the cursor at the end
        h.playlistFindClear.isVisible = query.isNotEmpty()
        h.playlistFind.doAfterTextChanged {
            h.playlistFindClear.isVisible = !it.isNullOrEmpty()
            query = it?.toString().orEmpty()
            render()
        }
        // A tap on a field that already has focus is only a click.
        h.playlistFind.setOnFocusChangeListener { _, focused -> if (focused) startFinding() }
        h.playlistFind.setOnClickListener { startFinding() }
        h.playlistFindClear.setOnClickListener { h.playlistFind.text = null }
        return h.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        searchRoom = recycler?.let { SearchRoom(it, header!!.playlistFindBar) }
        recycler?.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) stopFinding()
            }
        })
        bindHero()
        viewModel.playlistSongLiveList.observe(viewLifecycleOwner) { songs ->
            tracks = songs.orEmpty()
            render()
            refreshDownloads()
            if (songs != null && recommendations.isEmpty()) loadRecommendations()
        }
        library.library.observe(viewLifecycleOwner) {
            // Deleted elsewhere, or renamed.
            it.playlists.firstOrNull { p -> p.id == playlist.id }?.let { p ->
                playlist.name = p.name
                playlist.comment = p.comment
                playlist.changed = p.changed ?: playlist.changed
                playlist.coverArtId = p.coverArtId ?: playlist.coverArtId
                playlist.owner = p.owner ?: playlist.owner
                playlist.readonly = p.readonly ?: playlist.readonly
            }
            bindHero()
        }
        DownloadUtil.getDownloadTracker(requireContext()) // starts the download service's tracker
        if (viewModel.downloadingPlaylistId == playlist.id) pollDownloads()
    }

    override fun onPause() {
        stopFinding()
        super.onPause()
    }

    /** Brings the search bar to the top: lower down, the keyboard covers the results and maybe the bar. */
    private fun startFinding() {
        finding = true
        updateSearchRoom()
        val list = recycler ?: return
        val bar = header?.playlistFindBar ?: return
        list.post {
            if (!bar.isAttachedToWindow) return@post
            val place = Rect().also { list.offsetDescendantRectToMyCoords(bar, it) }
            val statusBar = ViewCompat.getRootWindowInsets(list)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
            val down = place.top - statusBar - (8 * resources.displayMetrics.density).toInt()
            if (down > 0) list.smoothScrollBy(0, down)
        }
    }

    private fun stopFinding() {
        finding = false
        updateSearchRoom()
        hideKeyboard()
    }

    private fun updateSearchRoom() {
        searchRoom?.set(finding || query.isNotBlank())
    }

    private fun hideKeyboard() {
        val view = view ?: return
        requireContext().getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    override fun onDestroyView() {
        main.removeCallbacksAndMessages(null)
        header = null
        searchRoom = null
        super.onDestroyView()
    }

    override fun queue() = visible()

    override fun songMenuArgs(row: SongRow.Track) = bundleOf(
        Constants.PLAYLIST_ID to playlist.id,
        // The server removes by place in the playlist, whatever order is showing.
        Constants.ITEM_POSITION to row.index,
    )

    private fun visible() = songs.currentList.mapNotNull { (it as? SongRow.Track)?.song }

    private fun row(): LibraryRow.Item = library.library.value?.item(playlist) ?: LibraryRow.Item(
        playlist, pinned = false, downloaded = download != PlaylistDownload.None,
        mine = playlist.owner == null || playlist.owner.equals(Preferences.getUser(), ignoreCase = true),
    )

    private fun bindHero() {
        val h = header ?: return
        val row = row()
        nameBackLink(h.pageTop.pageBack)
        h.playlistTitle.text = playlist.name
        h.playlistOwner.text = if (row.mine) getString(R.string.playlist_owner_by, getString(R.string.playlist_owner_you)) else PlaylistLibraryAdapter.owner(requireContext(), row)
        h.playlistOwner.isVisible = h.playlistOwner.text.isNotEmpty()
        h.playlistDescription.text = playlist.comment
        h.playlistDescription.isVisible = !playlist.comment.isNullOrBlank()
        CustomGlideRequest.Builder.from(requireContext(), playlist.coverArtId, CustomGlideRequest.ResourceType.Playlist).build().into(h.playlistCover)
        h.playlistCover.contentDescription = getString(R.string.playlist_cover_of, playlist.name)
        loadPalette(playlist.coverArtId)

        val online = !NetworkUtil.isServerUnreachable()
        h.playlistShare.isVisible = online
        // Others' playlists: Add to Library, which keeps it pinned at the top of Playlists.
        h.playlistEdit.isVisible = online || !row.mine
        if (row.mine) {
            h.playlistEdit.setImageResource(R.drawable.ic_edit)
            h.playlistEdit.contentDescription = getString(R.string.playlist_edit_description)
            h.playlistEdit.isActivated = false
            h.playlistEdit.setOnClickListener { actions.edit(playlist) }
        } else {
            h.playlistEdit.setImageResource(if (row.pinned) R.drawable.ic_check else R.drawable.ic_add)
            h.playlistEdit.isActivated = row.pinned
            h.playlistEdit.imageTintList = android.content.res.ColorStateList.valueOf(UIUtil.getThemeColor(requireContext(),
                if (row.pinned) com.google.android.material.R.attr.colorOnPrimary else com.google.android.material.R.attr.colorOnSurface))
            h.playlistEdit.contentDescription = getString(if (row.pinned) R.string.playlist_in_library else R.string.playlist_add_to_library)
            h.playlistEdit.setOnClickListener { library.setPinned(playlist, !row.pinned) }
        }
        renderMeta()
    }

    private fun renderMeta() {
        val h = header ?: return
        val count = tracks.size.takeIf { tracks.isNotEmpty() } ?: playlist.songCount
        val seconds = if (tracks.isNotEmpty()) tracks.sumOf { (it.duration ?: 0).toLong() } else playlist.duration
        h.playlistMeta.text = SearchSections.joined(
            PlaylistLibraryAdapter.songs(requireContext(), count),
            PlaylistLibraryAdapter.duration(requireContext(), seconds),
            playlist.changed?.let { getString(R.string.playlist_updated, PlaylistLibraryAdapter.ago(requireContext(), it.time)) },
        )
    }

    private fun render() {
        renderMeta()
        val h = header ?: return
        h.pageActions.pagePlay.isEnabled = tracks.isNotEmpty()
        h.pageActions.pageShuffle.isEnabled = tracks.isNotEmpty()
        val mine = canAddSongs()
        // Made before the results shrink, and given up only once the whole list is back.
        if (query.isNotBlank()) updateSearchRoom()
        songs.submitList(PlaylistDetail.rows(tracks, query, sort, downloaded,
            if (mine) recommendations else emptyList(), added)) { updateSearchRoom() }
    }

    // Download

    private val poll = Runnable { refreshDownloads() }

    /**
     * Reads what's on the device and what's still downloading, then looks again in half a second
     * while anything is: a download started here, from the Playlists tab or by a sync.
     */
    private fun refreshDownloads() {
        val id = playlist.id
        val ids = tracks.map { it.id }.toSet()
        val context = requireContext().applicationContext
        Thread {
            val list = AppDatabase.getInstance().downloadDao().getByPlaylistIdSync(id)
            val progress = downloadProgress(context).filterKeys { it in ids }
            main.post {
                if (header == null) return@post
                downloaded = list.map { it.id }.toSet()
                val ours = viewModel.downloadingPlaylistId == id
                val busy = ours || progress.isNotEmpty()
                val total = if (ours) viewModel.downloadTotalCount else ids.size
                download = PlaylistDetail.download(busy, list.size, total, list.sumOf { it.size ?: 0L })
                if (ours && download !is PlaylistDownload.Busy) viewModel.clearDownloadInProgress()
                songs.setDownloadProgress(progress)
                renderDownload()
                render()
                main.removeCallbacks(poll)
                if (download is PlaylistDownload.Busy) main.postDelayed(poll, 500)
            }
        }.start()
    }

    private fun pollDownloads() = refreshDownloads()

    /** Songs queued (0) or downloading (0–1) right now, by id. */
    private fun downloadProgress(context: android.content.Context): Map<String, Float> = runCatching {
        val map = HashMap<String, Float>()
        DownloadUtil.getDownloadManager(context).downloadIndex.getDownloads().use { cursor ->
            while (cursor.moveToNext()) {
                val d = cursor.download
                when (d.state) {
                    androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING -> map[d.request.id] = d.percentDownloaded.coerceAtLeast(0f) / 100f
                    androidx.media3.exoplayer.offline.Download.STATE_QUEUED -> map[d.request.id] = 0f
                }
            }
        }
        map
    }.getOrDefault(emptyMap())

    private fun renderDownload() {
        val h = header ?: return
        val state = download
        h.playlistDownloadRing.isVisible = state is PlaylistDownload.Busy
        h.playlistDownload.isActivated = state is PlaylistDownload.Done
        // A stop square inside the ring while busy; tapping it cancels.
        h.playlistDownloadIcon.setImageResource(when (state) {
            is PlaylistDownload.Busy -> R.drawable.ic_stop_small
            is PlaylistDownload.Done -> R.drawable.ic_download
            PlaylistDownload.None -> R.drawable.ic_download_outline
        })
        h.playlistDownloadIcon.imageTintList = if (state is PlaylistDownload.Busy) null else android.content.res.ColorStateList.valueOf(
            UIUtil.getThemeColor(requireContext(), if (state is PlaylistDownload.Done) com.google.android.material.R.attr.colorOnPrimary
            else com.google.android.material.R.attr.colorOnSurface))
        when (state) {
            PlaylistDownload.None -> {
                h.playlistDownloadStatus.text = ""
                h.playlistDownload.contentDescription = getString(R.string.playlist_download_description)
                h.playlistDownload.isEnabled = !NetworkUtil.isServerUnreachable()
            }
            is PlaylistDownload.Busy -> {
                h.playlistDownloadRing.setProgressCompat(if (state.total == 0) 0 else state.done * 100 / state.total, true)
                h.playlistDownloadStatus.text = getString(R.string.playlist_downloading_status, state.done, state.total)
                // Read out in 10% steps, not every song.
                val step = if (state.total == 0) 0 else state.done * 10 / state.total * 10
                h.playlistDownload.contentDescription = getString(R.string.playlist_downloading_description, step)
                h.playlistDownload.isEnabled = true
            }
            is PlaylistDownload.Done -> {
                h.playlistDownloadStatus.text = getString(R.string.playlist_downloaded_status, Formatter.formatShortFileSize(requireContext(), state.bytes))
                h.playlistDownload.contentDescription = getString(R.string.playlist_downloaded_description)
                h.playlistDownload.isEnabled = true
            }
        }
        ViewCompat.setStateDescription(h.playlistDownload, h.playlistDownloadStatus.text)
    }

    private fun onDownload() {
        when (download) {
            PlaylistDownload.None -> startDownload()
            is PlaylistDownload.Busy -> cancelDownload()
            is PlaylistDownload.Done -> actions.confirmRemoveDownloads(playlist) { refreshDownloads() }
        }
    }

    private fun startDownload() {
        if (NetworkUtil.isServerUnreachable()) return
        if (Preferences.getDownloadDirectoryUri() != null) {
            PlaylistTracks.download(requireContext(), playlist)
            actions.snackbar(getString(R.string.playlist_download_started, playlist.name))
            return
        }
        // One shot: the full list from the server, not the downloaded-only list shown at first.
        val songs = viewModel.fetchSongsForDownload()
        songs.observe(viewLifecycleOwner, object : androidx.lifecycle.Observer<List<Child>?> {
            override fun onChanged(value: List<Child>?) {
                if (value == null) return
                songs.removeObserver(this)
                if (value.isEmpty()) return
                viewModel.setDownloadInProgress(playlist.id, value.map { it.id }.distinct().size)
                PlaylistTracks.download(requireContext(), playlist)
                pollDownloads()
            }
        })
    }

    /** Stops the download, removing what it already fetched (and nothing other playlists hold). */
    private fun cancelDownload() {
        val pending = tracks.filter { it.id !in downloaded }
        viewModel.clearDownloadInProgress()
        if (pending.isNotEmpty()) {
            DownloadUtil.getDownloadTracker(requireContext()).remove(MappingUtil.mapDownloads(pending),
                pending.map { com.cappielloantonio.tempo.model.Download(it).apply { playlistId = playlist.id } })
        }
        PlaylistTracks.removeDownloads(requireContext(), playlist.id) { refreshDownloads() }
    }

    // Menu

    private fun menu(anchor: View) {
        val extras = buildList<Pair<Int, () -> Unit>> {
            add(R.string.playlist_sort_songs to { sortMenu(anchor) })
            if (download is PlaylistDownload.Done) add(R.string.playlist_sync_downloads to ::syncDownloads)
        }
        actions.playlistMenu(row().copy(downloaded = download is PlaylistDownload.Done), extras, ::leave)
    }

    private fun sortMenu(anchor: View) {
        val menu = FloatingMenu(anchor)
        listOf(PlaylistSongSort.DEFAULT to R.string.menu_sort_default, PlaylistSongSort.ARTIST to R.string.menu_sort_artist,
            PlaylistSongSort.TITLE to R.string.menu_sort_name).forEach { (value, label) ->
            menu.add(label, checked = value == sort) { sort = value; render() }
        }
        menu.show()
    }

    private fun syncDownloads() {
        if (NetworkUtil.isServerUnreachable()) {
            Toast.makeText(requireContext(), R.string.playlist_sync_downloads_unreachable, Toast.LENGTH_SHORT).show()
        } else {
            PlaylistSyncWorker.syncPlaylistNow(requireContext(), playlist.id)
            Toast.makeText(requireContext(), R.string.playlist_sync_downloads_started, Toast.LENGTH_SHORT).show()
        }
    }

    private fun leave() {
        if (left || !isAdded) return
        left = true
        findNavController().popBackStack()
    }

    // Recommendations

    /** Your own playlist, not a smart or auto-imported one, with the server there to take songs. */
    private fun canAddSongs() = row().mine && playlist.readonly != true && !NetworkUtil.isServerUnreachable()

    private fun loadRecommendations() {
        val seed = tracks.randomOrNull() ?: return
        if (!canAddSongs()) return
        val inPlaylist = tracks.map { it.id }.toSet()
        Thread {
            val similar = runCatching {
                App.getSubsonicClientInstance(false).browsingClient.getSimilarSongs2(seed.id, 20).execute()
                    .body()?.subsonicResponse?.similarSongs2?.songs
            }.getOrNull().orEmpty()
            main.post {
                if (header == null) return@post
                recommendations = PlaylistDetail.recommendations(similar, inPlaylist)
                render()
            }
        }.start()
    }

    override fun onRecommendation(row: SongRow.Recommendation) = play(listOf(row.song))

    /** Adds the song to the end of the playlist, or takes back one just added. */
    override fun onAdd(row: SongRow.Recommendation) {
        val repository = PlaylistRepository()
        val id = row.song.id
        if (id in added) {
            // It went in last; it's still last unless something else was added since.
            val index = tracks.indexOfLast { it.id == id }
            if (index >= 0) repository.removeSongFromPlaylist(playlist.id, index, null)
            added -= id
            render()
            return
        }
        added += id
        render()
        // No visibility: adding a song shouldn't touch whether the playlist is public.
        repository.addSongToPlaylist(playlist.id, arrayListOf(id), null, object : PlaylistRepository.AddToPlaylistCallback {
            override fun onSuccess() {
                if (!isAdded) return
                actions.snackbar(getString(R.string.playlist_added_song, playlist.name)) { onAdd(row.copy(added = true)) }
            }

            override fun onFailure() {
                added -= id
                if (isAdded) {
                    render()
                    Toast.makeText(requireContext(), R.string.playlist_chooser_dialog_toast_add_failure, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onRefused(message: String?) {
                added -= id
                if (!isAdded) return
                render()
                Toast.makeText(requireContext(),
                    message?.let { getString(R.string.playlist_add_refused, it) } ?: getString(R.string.playlist_chooser_dialog_toast_add_failure),
                    Toast.LENGTH_LONG).show()
            }

            override fun onAllSkipped() {}
        })
    }

    // Colours

    /** The header's blobs from the cover, over the page's own colour. */
    private fun loadPalette(cover: String?) {
        if (cover == paletteCover) return
        paletteCover = cover
        val surface = UIUtil.getThemeColor(requireContext(), com.google.android.material.R.attr.colorSurface)
        if (cover == null) {
            header?.pageBlobs?.setColors(LyricsPalette.DEFAULT.clone().also { it[0] = surface }, false)
            return
        }
        CustomGlideRequest.loadAlbumArtBitmap(requireContext(), cover, 200, object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (cover != paletteCover) return
                val colors = LyricsPalette.from(Palette.from(resource).generate())
                colors[0] = surface
                header?.pageBlobs?.setColors(colors, true)
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        })
    }
}
