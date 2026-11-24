package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.navigation.fragment.findNavController
import androidx.palette.graphics.Palette
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentPlaylistFolderBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.LyricsPalette
import com.cappielloantonio.tempo.util.PlaylistLibrary
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.common.util.concurrent.ListenableFuture

/** One playlist folder: its artwork, Play All / Shuffle, and what's inside, which edit mode reorders. */
@OptIn(UnstableApi::class)
class PlaylistFolderFragment : Fragment(), PlaylistLibraryAdapter.Listener {
    private var bind: FragmentPlaylistFolderBinding? = null
    private val viewModel: PlaylistLibraryViewModel by activityViewModels()
    private lateinit var adapter: PlaylistLibraryAdapter
    private lateinit var actions: PlaylistActions
    private lateinit var touchHelper: ItemTouchHelper
    private var mediaBrowser: ListenableFuture<MediaBrowser>? = null

    private val folderId get() = requireArguments().getLong(Constants.PLAYLIST_FOLDER_ID)
    private var folder: PlaylistFolder? = null
    private var editing = false
    /** The rows as dragged in edit mode, saved when a drag ends. */
    private var editRows = mutableListOf<LibraryRow>()
    private var paletteCover: String? = null
    private var left = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentPlaylistFolderBinding.inflate(inflater, container, false)
        bind = b
        actions = PlaylistActions(this, viewModel) { mediaBrowser }
        adapter = PlaylistLibraryAdapter(this).apply { inFolder = true }
        b.folderRecycler.layoutManager = LinearLayoutManager(requireContext())
        b.folderRecycler.adapter = adapter
        touchHelper = ItemTouchHelper(DragCallback())
        touchHelper.attachToRecyclerView(b.folderRecycler)

        // The page now starts under the status bar; keep the top bar below it.
        val top = b.folderContent.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(b.folderContent) { v, insets ->
            v.updatePadding(top = top + insets.getInsets(WindowInsetsCompat.Type.statusBars()).top)
            insets
        }
        b.folderBack.setOnClickListener { findNavController().popBackStack() }
        b.folderMore.setOnClickListener { anchor -> folder?.let { actions.folderMenu(it, anchor, ::leave) } }
        b.folderPlay.setOnClickListener { play(shuffle = false) }
        b.folderShuffle.setOnClickListener { play(shuffle = true) }
        b.folderEdit.setOnClickListener { setEditing(!editing) }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.library.observe(viewLifecycleOwner, ::render)
    }

    override fun onResume() {
        super.onResume()
        // Edge to edge, as on the album page, so the header colour runs under the status bar.
        val activity = activity as? MainActivity ?: return
        activity.applyImmersiveSystemBars()
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).isAppearanceLightStatusBars = !dark
    }

    override fun onPause() {
        (activity as? MainActivity)?.restoreDefaultSystemBars()
        super.onPause()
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
    }

    private fun render(library: PlaylistLibrary) {
        val b = bind ?: return
        val current = library.folder(folderId)
        if (current == null) {
            leave() // deleted, here or elsewhere
            return
        }
        folder = current
        val row = library.folderRow(current)
        b.folderTitle.text = current.name
        b.folderSubtitle.text = SearchSections.joined(
            getString(R.string.playlist_folder_kind, PlaylistLibraryAdapter.playlists(requireContext(), row.playlistCount)),
            PlaylistLibraryAdapter.duration(requireContext(), library.durationOf(folderId)),
        )
        b.folderArt.setCovers(row.covers)
        b.folderArt.contentDescription = getString(R.string.playlist_folder_artwork, current.name)
        b.folderBack.text = current.parentId?.let { library.folder(it)?.name } ?: getString(R.string.tab_title_playlists)
        b.folderBack.contentDescription = getString(R.string.playlist_back_to, b.folderBack.text)
        b.folderPlay.isEnabled = row.playlistCount > 0
        b.folderShuffle.isEnabled = row.playlistCount > 0
        loadPalette(row.covers.firstOrNull())

        editRows = library.folderContents(folderId).toMutableList()
        adapter.submitList(if (editing) editRows.toList() else editRows + LibraryRow.AddPlaylists)
    }

    /** Colours the header blobs from the first cover, keeping the page's own colour as the base. */
    private fun loadPalette(cover: String?) {
        if (cover == paletteCover) return
        paletteCover = cover
        val surface = UIUtil.getThemeColor(requireContext(), com.google.android.material.R.attr.colorSurface)
        if (cover == null) {
            bind?.folderBlobs?.setColors(LyricsPalette.DEFAULT.clone().also { it[0] = surface }, true)
            return
        }
        CustomGlideRequest.loadAlbumArtBitmap(requireContext(), cover, 200, object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (cover != paletteCover) return
                val colors = LyricsPalette.from(Palette.from(resource).generate())
                colors[0] = surface
                bind?.folderBlobs?.setColors(colors, true)
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        })
    }

    private fun leave() {
        if (left || !isAdded) return
        left = true
        findNavController().popBackStack()
    }

    private fun play(shuffle: Boolean) {
        val library = viewModel.library.value ?: return
        actions.play(library.allPlaylistsIn(folderId), shuffle)
    }

    private fun setEditing(on: Boolean) {
        editing = on
        adapter.editing = on
        bind?.folderEdit?.setText(if (on) R.string.playlist_done else R.string.playlist_edit)
        viewModel.library.value?.let(::render)
    }

    private fun saveOrder() {
        val library = viewModel.library.value ?: return
        val (folders, entries) = library.reordered(folderId, editRows)
        viewModel.background { viewModel.folders.saveOrder(folders, entries) }
    }

    // Adapter

    override fun onPlaylist(row: LibraryRow.Item) {
        findNavController().navigate(R.id.playlistPageFragment,
            bundleOf(Constants.PLAYLIST_OBJECT to row.playlist, "is_offline" to false))
    }

    override fun onPlaylistMore(row: LibraryRow.Item, anchor: View) = actions.playlistMenu(row, anchor)

    override fun onFolder(row: LibraryRow.Folder) {
        findNavController().navigate(R.id.playlistFolderFragment, bundleOf(Constants.PLAYLIST_FOLDER_ID to row.folder.id))
    }

    override fun onFolderMore(row: LibraryRow.Folder, anchor: View) = actions.folderMenu(row.folder, anchor)

    /** Takes the row out of this folder, up to its parent; nothing is deleted. */
    override fun onRemove(row: LibraryRow) {
        val parent = folder?.parentId
        val folders = viewModel.folders
        val id = folderId
        when (row) {
            is LibraryRow.Item -> {
                viewModel.background { folders.movePlaylistToFolder(row.playlist.id, parent) }
                actions.snackbar(getString(R.string.playlist_removed_from_folder, row.playlist.name)) {
                    viewModel.background { folders.movePlaylistToFolder(row.playlist.id, id) }
                }
            }
            is LibraryRow.Folder -> {
                viewModel.background { folders.moveFolder(row.folder.id, parent) }
                actions.snackbar(getString(R.string.playlist_removed_from_folder, row.folder.name)) {
                    viewModel.background { folders.moveFolder(row.folder.id, id) }
                }
            }
            else -> Unit
        }
    }

    override fun onStartDrag(holder: RecyclerView.ViewHolder) = touchHelper.startDrag(holder)

    override fun onMoveBy(row: LibraryRow, delta: Int) {
        val from = editRows.indexOf(row)
        val to = from + delta
        if (from < 0 || to !in editRows.indices || !sameKind(from, to)) return
        editRows.add(to, editRows.removeAt(from))
        adapter.submitList(editRows.toList())
        saveOrder()
    }

    /** Sub-folders always come before playlists, so each only moves among its own kind. */
    private fun sameKind(from: Int, to: Int) = editRows[from].javaClass == editRows[to].javaClass

    /** A multi-select list of the playlists not already in this folder. */
    override fun onAddPlaylists() {
        val library = viewModel.library.value ?: return
        val candidates = library.playlists.filter { library.folderOf(it.id) != folderId }.sortedBy { it.name?.lowercase() }
        if (candidates.isEmpty()) {
            actions.snackbar(getString(R.string.playlist_add_none))
            return
        }
        val checked = BooleanArray(candidates.size)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.playlist_add_playlists)
            .setMultiChoiceItems(candidates.map { it.name }.toTypedArray(), checked) { _, which, on -> checked[which] = on }
            .setPositiveButton(R.string.playlist_add) { _, _ ->
                val picked = candidates.filterIndexed { i, _ -> checked[i] }
                if (picked.isEmpty()) return@setPositiveButton
                val previous = picked.associate { it.id to library.folderOf(it.id) }
                val folders = viewModel.folders
                val id = folderId
                viewModel.background { picked.forEach { folders.movePlaylistToFolder(it.id, id) } }
                actions.snackbar(resources.getQuantityString(R.plurals.playlist_added_to_folder, picked.size, picked.size, folder?.name)) {
                    viewModel.background { previous.forEach { (playlist, from) -> folders.movePlaylistToFolder(playlist, from) } }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Drag by the handle to reorder in edit mode; the new order is saved on drop. */
    private inner class DragCallback : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun isLongPressDragEnabled() = false

        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (!editing || from !in editRows.indices || to !in editRows.indices || !sameKind(from, to)) return false
            editRows.add(to, editRows.removeAt(from))
            adapter.submitList(editRows.toList())
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            if (editing) saveOrder()
        }
    }
}
