package com.cappielloantonio.tempo.ui.fragment

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentDownloadBinding
import com.cappielloantonio.tempo.interfaces.ClickCallback
import com.cappielloantonio.tempo.model.DownloadStack
import com.cappielloantonio.tempo.repository.DownloadRepository
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.DownloadHorizontalAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.adapter.SongRowAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.DownloadUtil
import com.cappielloantonio.tempo.util.DownloadedSongSort
import com.cappielloantonio.tempo.util.DownloadedSongs
import com.cappielloantonio.tempo.util.ExternalAudioReader
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.DownloadViewModel
import com.cappielloantonio.tempo.viewmodel.PlaybackViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.common.util.concurrent.ListenableFuture

/**
 * Downloads: Collections browses what's downloaded by album, artist, genre or year; Songs lists
 * every downloaded song with its size, to find, sort and play.
 */
@OptIn(UnstableApi::class)
class DownloadFragment : Fragment(), ClickCallback, SongRowAdapter.Listener {
    private var bind: FragmentDownloadBinding? = null
    private val model: DownloadViewModel by activityViewModels()
    private val playback: PlaybackViewModel by activityViewModels()
    private lateinit var collections: DownloadHorizontalAdapter
    private lateinit var songs: SongRowAdapter
    private var mediaBrowser: ListenableFuture<MediaBrowser>? = null

    /** By album, artist and so on; null until the database answers. */
    private var grouped: List<Child>? = null

    /** Newest first, for the Songs half. */
    private var newest: List<Child> = emptyList()

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = model.popViewStack()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentDownloadBinding.inflate(inflater, container, false)
        bind = b
        collections = DownloadHorizontalAdapter(this)
        songs = SongRowAdapter(this)
        b.downloadedRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        b.downloadSettings.setOnClickListener(::showMenu)
        b.downloadShowCollections.setOnClickListener { setShowSongs(false) }
        b.downloadShowSongs.setOnClickListener { setShowSongs(true) }
        b.downloadedGoBackImageView.setOnClickListener { model.popViewStack() }
        b.shuffleDownloadedButton.setOnClickListener {
            collections.shuffling?.takeIf { it.isNotEmpty() }?.let { play(it.shuffled(), 0) }
        }
        b.downloadCollectionsFind.libraryFind.setHint(R.string.download_find_collections_hint)
        b.downloadCollectionsFind.libraryFind.doOnTextChanged { text, _, _, _ -> collections.setSearchQuery(text?.toString().orEmpty()) }
        b.downloadSongsFind.libraryFind.setHint(R.string.download_find_songs_hint)
        b.downloadSongsFind.libraryFind.doOnTextChanged { _, _, _, _ -> renderSongs() }
        b.downloadPlayShuffle.pagePlay.setOnClickListener { play(queue(), 0) }
        b.downloadPlayShuffle.pageShuffle.setOnClickListener { play(queue().shuffled(), 0) }
        bindSorts()
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)
        model.getDownloadedTracks(viewLifecycleOwner).observe(viewLifecycleOwner) { list ->
            if (list == null) return@observe
            grouped = list
            renderCollections()
            renderMode()
        }
        DownloadRepository().liveDownloadNewestFirst.observe(viewLifecycleOwner) { list ->
            newest = list
            renderSongs()
        }
        model.viewStack.observe(viewLifecycleOwner) { renderCollections() }
        model.refreshResult.observe(viewLifecycleOwner) { count ->
            if (count == null) return@observe
            val text = when (count) {
                -1 -> getString(R.string.download_refresh_no_directory)
                0 -> getString(R.string.download_refresh_no_changes)
                else -> resources.getQuantityString(R.plurals.download_refresh_removed, count, count)
            }
            Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
        }
        playback.currentSongId.observe(viewLifecycleOwner) { songs.setNowPlaying(it, playback.isPlaying.value == true) }
        playback.isPlaying.observe(viewLifecycleOwner) { songs.setNowPlaying(playback.currentSongId.value, it == true) }
    }

    override fun onStart() {
        super.onStart()
        mediaBrowser = MediaBrowser.Builder(requireContext(),
            SessionToken(requireContext(), ComponentName(requireContext(), MediaService::class.java))).buildAsync()
        MediaManager.registerPlaybackObserver(mediaBrowser, playback)
        (activity as? MainActivity)?.apply {
            setBottomNavigationBarVisibility(true)
            setBottomSheetVisibility(true)
        }
    }

    override fun onStop() {
        mediaBrowser?.let(MediaBrowser::releaseFuture)
        super.onStop()
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }

    // Collections | Songs

    private fun setShowSongs(show: Boolean) {
        model.showSongs = show
        renderMode()
    }

    private fun renderMode() {
        val b = bind ?: return
        val list = grouped
        val empty = list != null && list.isEmpty()
        val showSongs = model.showSongs
        b.loadingProgressBar.isVisible = list == null
        b.emptyDownloadLayout.isVisible = empty
        b.downloadShowCollections.isSelected = !showSongs
        b.downloadShowSongs.isSelected = showSongs
        b.downloadSongsControls.isVisible = showSongs && !empty
        b.downloadCollectionsControls.isVisible = !showSongs && !empty
        b.downloadedRecyclerView.isVisible = !empty
        val adapter = if (showSongs) songs else collections
        if (b.downloadedRecyclerView.adapter !== adapter) b.downloadedRecyclerView.adapter = adapter
        val pad = if (showSongs) 0 else (12 * resources.displayMetrics.density).toInt()
        b.downloadedRecyclerView.setPadding(pad, b.downloadedRecyclerView.paddingTop, pad, b.downloadedRecyclerView.paddingBottom)
        back.isEnabled = !showSongs && (model.viewStack.value?.size ?: 0) > 1
        renderSongs()
    }

    // Collections

    private fun renderCollections() {
        val b = bind ?: return
        val list = grouped ?: return
        val stack = model.viewStack.value ?: return
        val level = stack.last()
        // An artist opens onto their albums; everything else onto songs.
        val shows = if (level.id == Constants.DOWNLOAD_TYPE_ARTIST) Constants.DOWNLOAD_TYPE_ALBUM else Constants.DOWNLOAD_TYPE_TRACK
        collections.setItems(shows, level.id, level.view, list)
        b.downloadedGoBackImageView.isVisible = stack.size > 1
        back.isEnabled = !model.showSongs && stack.size > 1
    }

    override fun onYearClick(bundle: Bundle) = push(Constants.DOWNLOAD_TYPE_YEAR, bundle)
    override fun onGenreClick(bundle: Bundle) = push(Constants.DOWNLOAD_TYPE_GENRE, bundle)
    override fun onArtistClick(bundle: Bundle) = push(Constants.DOWNLOAD_TYPE_ARTIST, bundle)
    override fun onAlbumClick(bundle: Bundle) = push(Constants.DOWNLOAD_TYPE_ALBUM, bundle)

    private fun push(type: String, bundle: Bundle) = model.pushViewStack(DownloadStack(type, bundle.getString(type)))

    override fun onMediaClick(bundle: Bundle) {
        MediaManager.startQueue(mediaBrowser, bundle.getParcelableArrayList(Constants.TRACKS_OBJECT), bundle.getInt(Constants.ITEM_POSITION))
        (activity as? MainActivity)?.setBottomSheetInPeek(true)
    }

    override fun onMediaLongClick(bundle: Bundle) = com.cappielloantonio.tempo.ui.menu.TrackMenus.open(this, bundle)

    override fun onDownloadGroupLongClick(bundle: Bundle) = findNavController().navigate(R.id.downloadBottomSheetDialog, bundle)

    // Songs

    private val sorts = listOf(
        DownloadedSongSort.TITLE to R.string.album_sort_title,
        DownloadedSongSort.ARTIST to R.string.album_sort_artist,
        DownloadedSongSort.RECENT to R.string.download_sort_recent,
        DownloadedSongSort.SIZE to R.string.download_sort_size,
    )

    private fun bindSorts() {
        val b = bind ?: return
        LibraryPage.bindPills(b.downloadSorts, sorts.map { getString(it.second) }, sorts.indexOfFirst { it.first == model.songSort }) {
            model.songSort = sorts[it].first
            renderSongs()
            b.downloadedRecyclerView.scrollToPosition(0)
        }
    }

    private fun renderSongs() {
        val b = bind ?: return
        val total = DownloadedSongs.totalBytes(newest)
        b.downloadSummary.text = getString(R.string.download_summary,
            resources.getQuantityString(R.plurals.download_song_count, newest.size, newest.size),
            Formatter.formatShortFileSize(requireContext(), total))
        val query = b.downloadSongsFind.libraryFind.text.toString()
        val rows = DownloadedSongs.rows(newest, query, model.songSort) { Formatter.formatShortFileSize(requireContext(), it) }
        songs.submitList(rows)
        val showing = model.showSongs && newest.isNotEmpty()
        b.downloadNoMatch.isVisible = showing && rows.isEmpty()
        val letters = rows.filterIsInstance<SongRow.Header>().map { it.label }
        LibraryPage.bindRail(b.downloadRail, if (showing && query.isBlank()) letters else emptyList()) { letter ->
            val at = songs.currentList.indexOfFirst { it is SongRow.Header && it.label == letter }
            if (at >= 0) {
                b.downloadAppBar.setExpanded(false)
                (b.downloadedRecyclerView.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(at, 0)
            }
        }
        if (model.showSongs) {
            val end = if (b.downloadRail.isVisible) (18 * resources.displayMetrics.density).toInt() else 0
            b.downloadedRecyclerView.setPadding(0, b.downloadedRecyclerView.paddingTop, end, b.downloadedRecyclerView.paddingBottom)
        }
    }

    /** The songs as listed: tapping one plays these from there. */
    private fun queue() = songs.currentList.filterIsInstance<SongRow.Track>().map { it.song }

    private fun play(list: List<Child>, start: Int) {
        if (list.isEmpty()) return
        MediaManager.startQueue(mediaBrowser, list, start)
        (activity as? MainActivity)?.setBottomSheetInPeek(true)
    }

    override fun onTrack(row: SongRow.Track) {
        if (row.song.id == playback.currentSongId.value) {
            val browser = mediaBrowser?.takeIf { it.isDone }?.get() ?: return
            if (browser.isPlaying) browser.pause() else browser.play()
            return
        }
        val list = queue()
        play(list, list.indexOfFirst { it.id == row.song.id }.coerceAtLeast(0))
    }

    override fun onTrackMore(row: SongRow.Track, anchor: View) =
        findNavController().navigate(R.id.songBottomSheetDialog, bundleOf(Constants.TRACK_OBJECT to row.song))

    override fun onTrackLongPress(row: SongRow.Track, anchor: View) =
        com.cappielloantonio.tempo.ui.menu.TrackQuickMenu.show(this, bundleOf(Constants.TRACK_OBJECT to row.song))

    // Settings

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.download_popup_menu, popup.menu)
        // Grouping is what Collections is for; Songs has its own sorts.
        listOf(R.id.menu_download_group_by_track, R.id.menu_download_group_by_album, R.id.menu_download_group_by_artist,
            R.id.menu_download_group_by_genre, R.id.menu_download_group_by_year).forEach { popup.menu.findItem(it).isVisible = !model.showSongs }
        popup.setOnMenuItemClickListener { item ->
            val group = when (item.itemId) {
                R.id.menu_download_group_by_track -> Constants.DOWNLOAD_TYPE_TRACK
                R.id.menu_download_group_by_album -> Constants.DOWNLOAD_TYPE_ALBUM
                R.id.menu_download_group_by_artist -> Constants.DOWNLOAD_TYPE_ARTIST
                R.id.menu_download_group_by_genre -> Constants.DOWNLOAD_TYPE_GENRE
                R.id.menu_download_group_by_year -> Constants.DOWNLOAD_TYPE_YEAR
                else -> null
            }
            when {
                group != null -> {
                    model.initViewStack(DownloadStack(group, null))
                    Preferences.setDefaultDownloadViewType(group)
                }
                item.itemId == R.id.menu_download_refresh -> model.refreshExternalDownloads()
                item.itemId == R.id.menu_download_set_directory ->
                    @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_DIRECTORY)
                item.itemId == R.id.menu_download_delete_all -> confirmDeleteAll()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    private fun confirmDeleteAll() {
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.delete_download_storage_dialog_title)
            .setMessage(R.string.delete_download_storage_dialog_summary)
            .setNegativeButton(R.string.delete_download_storage_dialog_negative_button) { dialog, _ -> dialog.cancel() }
            .setPositiveButton(R.string.delete_download_storage_dialog_positive_button) { _, _ ->
                DownloadUtil.getDownloadTracker(requireContext()).removeAll()
                Toast.makeText(requireContext(), R.string.download_delete_all_done, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK_DIRECTORY || resultCode != Activity.RESULT_OK || uri == null) return
        requireContext().contentResolver.takePersistableUriPermission(uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        Preferences.setDownloadDirectoryUri(uri.toString())
        ExternalAudioReader.refreshCache()
        Toast.makeText(requireContext(), R.string.download_directory_saved, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val PICK_DIRECTORY = 1002
    }
}
