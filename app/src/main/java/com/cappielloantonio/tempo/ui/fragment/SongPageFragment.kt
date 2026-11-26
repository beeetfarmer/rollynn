package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSongPageBinding
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.adapter.SongRowAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.PlaybackViewModel
import com.google.common.util.concurrent.ListenableFuture

/**
 * What a playlist and Liked Songs share: a list headed by the page's own header, an edge-to-edge
 * status bar, the player for tapping a song, and the now-playing highlight.
 */
@OptIn(UnstableApi::class)
abstract class SongPageFragment : Fragment(), SongRowAdapter.Listener {
    protected var recycler: RecyclerView? = null
    protected lateinit var songs: SongRowAdapter
    protected var mediaBrowser: ListenableFuture<MediaBrowser>? = null
    private val playback: PlaybackViewModel by activityViewModels()

    /** The header, the list's first item. */
    protected abstract fun createHeader(inflater: LayoutInflater, parent: ViewGroup): View

    /** Anything under the songs, the list's last item. */
    protected open fun createFooter(inflater: LayoutInflater, parent: ViewGroup): View? = null

    /** The songs in play order: tapping one plays these from there. */
    abstract fun queue(): List<Child>

    /** What a song's menu needs on top of the song itself. */
    protected open fun songMenuArgs(row: SongRow.Track): Bundle = Bundle()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSongPageBinding.inflate(inflater, container, false)
        recycler = b.songPageRecycler
        songs = SongRowAdapter(this)
        // Before the header: inflating into the list asks its layout manager for layout params.
        b.songPageRecycler.layoutManager = LinearLayoutManager(requireContext())
        val header = createHeader(inflater, b.songPageRecycler)
        val footer = createFooter(inflater, b.songPageRecycler)
        b.songPageRecycler.adapter = ConcatAdapter(listOfNotNull(FixedView(header), songs, footer?.let(::FixedView)))
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        playback.currentSongId.observe(viewLifecycleOwner) { songs.setNowPlaying(it, playback.isPlaying.value == true) }
        playback.isPlaying.observe(viewLifecycleOwner) { songs.setNowPlaying(playback.currentSongId.value, it == true) }
        // Liked or rated from the song menu or the player: the rows' heart and stars follow.
        MediaManager.getFavoriteEvent().observe(viewLifecycleOwner) { event ->
            val id = event[0] as? String ?: return@observe
            songsWithId(id).forEach { it.starred = event[1] as java.util.Date? }
            songs.songChanged(id)
        }
        MediaManager.getRatingEvent().observe(viewLifecycleOwner) { event ->
            val id = event[0] as? String ?: return@observe
            songsWithId(id).forEach { it.userRating = event[1] as Int? }
            songs.songChanged(id)
        }
    }

    private fun songsWithId(id: String) = songs.currentList.mapNotNull { (it as? SongRow.Track)?.song?.takeIf { s -> s.id == id } }

    override fun onStart() {
        super.onStart()
        mediaBrowser = MediaBrowser.Builder(requireContext(),
            SessionToken(requireContext(), ComponentName(requireContext(), MediaService::class.java))).buildAsync()
        MediaManager.registerPlaybackObserver(mediaBrowser, playback)
    }

    override fun onStop() {
        mediaBrowser?.let(MediaBrowser::releaseFuture)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        ImmersivePage.enter(this)
    }

    override fun onPause() {
        ImmersivePage.leave(this)
        super.onPause()
    }

    override fun onDestroyView() {
        recycler = null
        super.onDestroyView()
    }

    /** Wires the shared top bar: the back link names where it goes. */
    protected fun bindTopBar(back: android.widget.TextView, more: View, moreLabel: Int, onMore: (View) -> Unit) {
        nameBackLink(back)
        back.setOnClickListener { findNavController().popBackStack() }
        more.contentDescription = getString(moreLabel)
        more.setOnClickListener(onMore)
    }

    /** Again whenever the folder it names may have loaded or been renamed. */
    protected fun nameBackLink(back: android.widget.TextView) {
        back.text = ImmersivePage.backLabel(this)
        back.contentDescription = getString(R.string.playlist_back_to, back.text)
    }

    protected fun play(list: List<Child>, start: Int = 0, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        if (shuffle) MediaManager.startQueue(mediaBrowser, list.shuffled(), 0) else MediaManager.startQueue(mediaBrowser, list, start)
        (activity as? MainActivity)?.setBottomSheetInPeek(true)
    }

    /** Plays from the tapped song; tapping the song that's on pauses or resumes it. */
    override fun onTrack(row: SongRow.Track) {
        if (row.song.id == playback.currentSongId.value) {
            val browser = mediaBrowser?.takeIf { it.isDone }?.get() ?: return
            if (browser.isPlaying) browser.pause() else browser.play()
            return
        }
        val list = queue()
        play(list, list.indexOfFirst { it.id == row.song.id }.coerceAtLeast(0))
    }

    override fun onTrackMore(row: SongRow.Track, anchor: View) {
        findNavController().navigate(R.id.songBottomSheetDialog, menuArgs(row))
    }

    override fun onTrackLongPress(row: SongRow.Track, anchor: View) =
        com.cappielloantonio.tempo.ui.menu.TrackQuickMenu.show(this, menuArgs(row))

    private fun menuArgs(row: SongRow.Track): Bundle =
        songMenuArgs(row).apply { putAll(bundleOf(Constants.TRACK_OBJECT to row.song)) }

    /** A single, never-rebound view at the top or bottom of the list. */
    private class FixedView(private val view: View) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = 1
        override fun getItemViewType(position: Int) = R.layout.fragment_song_page
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(view) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
    }
}
