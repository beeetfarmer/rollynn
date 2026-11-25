package com.cappielloantonio.tempo.ui.fragment

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.findNavController
import androidx.palette.graphics.Palette
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FooterPlaylistEditBinding
import com.cappielloantonio.tempo.databinding.HeaderPlaylistEditBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.repository.PlaylistRepository
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LyricsPalette
import com.cappielloantonio.tempo.util.PlaylistDetail
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel

/** Editing a playlist on a page that looks like it: name, description, reorder and remove songs. */
@OptIn(UnstableApi::class)
class PlaylistEditFragment : SongPageFragment() {
    /** The songs as edited, kept across rotation; null until loaded. */
    class Edits : ViewModel() {
        var original: List<Child>? = null
        /** Each song with a key of its own, as a playlist can hold a song twice. */
        var songs: MutableList<Pair<Long, Child>>? = null
    }

    private var header: HeaderPlaylistEditBinding? = null
    private val edits: Edits by viewModels()
    private val library: PlaylistLibraryViewModel by activityViewModels()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var touchHelper: ItemTouchHelper
    private var saving = false

    private val playlist: Playlist get() = requireArguments().getParcelable(Constants.PLAYLIST_OBJECT)!!

    override fun createHeader(inflater: LayoutInflater, parent: ViewGroup): View {
        val h = HeaderPlaylistEditBinding.inflate(inflater, parent, false)
        header = h
        ImmersivePage.padBelowStatusBar(h.pageHeader)
        h.editCancel.setOnClickListener { findNavController().popBackStack() }
        h.editSave.setOnClickListener { save() }
        if (h.editName.text.isNullOrEmpty()) h.editName.setText(playlist.name)
        if (h.editDescription.text.isNullOrEmpty()) h.editDescription.setText(playlist.comment)
        CustomGlideRequest.Builder.from(requireContext(), playlist.coverArtId, CustomGlideRequest.ResourceType.Playlist).build().into(h.editCover)
        loadPalette(playlist.coverArtId)
        return h.root
    }

    override fun createFooter(inflater: LayoutInflater, parent: ViewGroup): View {
        val f = FooterPlaylistEditBinding.inflate(inflater, parent, false)
        f.editDelete.setOnClickListener {
            PlaylistActions(this, library) { mediaBrowser }.confirmDeletePlaylist(playlist) {
                // Past the playlist's own page too: it's gone.
                findNavController().popBackStack(R.id.playlistPageFragment, true)
            }
        }
        return f.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        songs.editing = true
        touchHelper = ItemTouchHelper(Reorder())
        touchHelper.attachToRecyclerView(recycler)
        if (edits.songs == null) {
            val live = PlaylistRepository().getPlaylistSongs(playlist.id)
            live.observe(viewLifecycleOwner) { list ->
                if (list == null || edits.songs != null) return@observe
                edits.original = list
                edits.songs = list.mapIndexed { i, song -> i.toLong() to song }.toMutableList()
                render()
            }
        } else {
            render()
        }
    }

    override fun onDestroyView() {
        header = null
        super.onDestroyView()
    }

    override fun queue() = emptyList<Child>()

    override fun onTrack(row: SongRow.Track) {}

    override fun onTrackMore(row: SongRow.Track, anchor: View) {}

    private fun render() {
        val list = edits.songs.orEmpty()
        header?.editSongsLabel?.text = getString(R.string.playlist_edit_songs, list.size)
        songs.submitList(list.mapIndexed { i, (key, song) -> SongRow.Track(song, i, song.artist.orEmpty(), false, key = "e$key") })
    }

    override fun onRemove(row: SongRow.Track) {
        edits.songs?.removeAll { "e${it.first}" == row.key }
        render()
    }

    override fun onStartDrag(holder: RecyclerView.ViewHolder) = touchHelper.startDrag(holder)

    private inner class Reorder : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun isLongPressDragEnabled() = false

        override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val list = edits.songs ?: return false
            if (vh.bindingAdapter !== songs || target.bindingAdapter !== songs) return false
            val from = vh.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from !in list.indices || to !in list.indices) return false
            list.add(to, list.removeAt(from))
            render()
            return true
        }

        override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {}
    }

    /** Sends only what changed, then goes back to the playlist. */
    private fun save() {
        val h = header ?: return
        if (saving) return
        val name = h.editName.text.toString().trim()
        if (name.isEmpty()) {
            h.editName.error = getString(R.string.error_required)
            return
        }
        val plan = PlaylistDetail.edits(
            playlist.name, playlist.comment, edits.original?.map { it.id },
            name, h.editDescription.text.toString().trim(), edits.songs?.map { it.second.id },
        )
        if (plan.isEmpty) {
            findNavController().popBackStack()
            return
        }
        saving = true
        val id = playlist.id
        val app = requireContext().applicationContext
        Thread {
            val client = App.getSubsonicClientInstance(false).playlistClient
            val ok = runCatching {
                (!plan.details || PlaylistRepository.isOk(client.updatePlaylistDetails(id, plan.name, plan.comment).execute())) &&
                    (plan.songs == null || PlaylistRepository.isOk(client.replacePlaylistSongs(id, ArrayList(plan.songs)).execute()))
            }.getOrDefault(false)
            main.post {
                saving = false
                if (ok) {
                    val repository = PlaylistRepository()
                    if (plan.details) {
                        repository.updateLocalPinnedPlaylistName(id, plan.name)
                        playlist.name = plan.name
                        playlist.comment = plan.comment
                    }
                    repository.notifyPlaylistChanged()
                    library.refresh()
                }
                if (!isAdded) return@post
                if (ok) findNavController().popBackStack()
                else Toast.makeText(app, R.string.playlist_edit_failed, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun loadPalette(cover: String?) {
        val surface = UIUtil.getThemeColor(requireContext(), com.google.android.material.R.attr.colorSurface)
        if (cover == null) {
            header?.pageBlobs?.setColors(LyricsPalette.DEFAULT.clone().also { it[0] = surface }, false)
            return
        }
        CustomGlideRequest.loadAlbumArtBitmap(requireContext(), cover, 200, object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                val colors = LyricsPalette.from(Palette.from(resource).generate())
                colors[0] = surface
                header?.pageBlobs?.setColors(colors, true)
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        })
    }
}
