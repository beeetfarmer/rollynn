package com.cappielloantonio.tempo.ui.fragment

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.fragment.app.Fragment
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.repository.SharingRepository
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.dialog.PlaylistFolderChooserDialog
import com.cappielloantonio.tempo.ui.dialog.PlaylistFolderEditorDialog
import com.cappielloantonio.tempo.ui.menu.OptionsSheet
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistTracks
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.common.util.concurrent.ListenableFuture

/** The playlist and folder actions the Playlists tab and folder screens share. */
@OptIn(UnstableApi::class)
class PlaylistActions(
    private val fragment: Fragment,
    private val viewModel: PlaylistLibraryViewModel,
    private val mediaBrowser: () -> ListenableFuture<MediaBrowser>?,
) {
    private val context get() = fragment.requireContext()
    private val main = Handler(Looper.getMainLooper())
    private val folders get() = viewModel.folders

    // Playing

    /** Plays (or shuffles) every song of [playlists], in order. */
    fun play(playlists: List<Playlist>, shuffle: Boolean) {
        if (playlists.isEmpty()) return
        PlaylistTracks.load(playlists.map { it.id }) { songs ->
            if (songs.isEmpty() || !fragment.isAdded) return@load
            val queue = if (shuffle) songs.shuffled() else songs
            MediaManager.startQueue(mediaBrowser(), queue, 0)
            (fragment.activity as? MainActivity)?.setBottomSheetInPeek(true)
        }
    }

    private fun enqueue(playlist: Playlist, next: Boolean) {
        PlaylistTracks.load(listOf(playlist.id)) { songs ->
            if (songs.isEmpty() || !fragment.isAdded) return@load
            MediaManager.enqueue(mediaBrowser(), songs, next)
            snackbar(context.getString(if (next) R.string.playlist_queued_next else R.string.playlist_queued, playlist.name))
        }
    }

    // Menus

    /** The menu for [playlist] where there's no library row at hand (Library and Home); [onDeleted] refreshes their list. */
    fun playlistMenu(playlist: Playlist, onDeleted: Runnable?) {
        val library = viewModel.library.value
        val row = library?.item(playlist)
            ?: LibraryRow.Item(playlist, false, false, playlist.owner.equals(com.cappielloantonio.tempo.util.Preferences.getUser(), ignoreCase = true))
        playlistMenu(row, onDeleted = onDeleted?.let { { it.run() } })
    }

    /**
     * The playlist's options sheet. A playlist's own page adds [extras] after Edit and leaves
     * through [onDeleted] when the playlist is deleted.
     */
    @JvmOverloads
    fun playlistMenu(
        row: LibraryRow.Item,
        extras: List<Pair<Int, () -> Unit>> = emptyList(),
        onDeleted: (() -> Unit)? = null,
    ) {
        val playlist = row.playlist
        val offline = NetworkUtil.isServerUnreachable()
        val count = playlist.songCount
        val sheet = OptionsSheet(context).header(playlist.name,
            context.resources.getQuantityString(R.plurals.playlist_song_count_label, count, count), playlist.coverArtId)
        if (row.downloaded) {
            sheet.tile(R.string.playlist_remove_downloads, R.drawable.ic_menu_download) { confirmRemoveDownloads(playlist) }
        } else if (!offline) {
            sheet.tile(R.string.menu_download_all_button, R.drawable.ic_menu_download) {
                PlaylistTracks.download(context, playlist)
                snackbar(context.getString(R.string.playlist_download_started, playlist.name))
            }
        }
        sheet.tile(if (row.pinned) R.string.playlist_unpin else R.string.playlist_pin, if (row.pinned) R.drawable.ic_menu_unpin else R.drawable.ic_menu_pin) { pinPlaylist(playlist, !row.pinned) }
        if (!offline) sheet.tile(R.string.playlist_share, R.drawable.ic_menu_share) { share(playlist) }

        sheet.row(R.string.playlist_play_next, R.drawable.ic_menu_play_next) { enqueue(playlist, true) }
        sheet.row(R.string.playlist_add_to_queue, R.drawable.ic_menu_play_last) { enqueue(playlist, false) }
        sheet.group()
        if (row.mine && !offline) sheet.row(R.string.menu_edit, R.drawable.ic_menu_edit) { edit(playlist) }
        sheet.row(R.string.playlist_move_to_folder_ellipsis, R.drawable.ic_menu_folder) { movePlaylist(playlist) }
        extras.forEach { (label, action) -> sheet.row(label, extraIcon(label)) { action() } }
        sheet.group()
        if (row.mine && !offline) sheet.row(R.string.menu_delete, R.drawable.ic_menu_trash, danger = true) { confirmDeletePlaylist(playlist, onDeleted) }
        sheet.show()
    }

    private fun extraIcon(label: Int) = when (label) {
        R.string.playlist_find -> R.drawable.ic_menu_search
        R.string.playlist_sync_downloads -> R.drawable.ic_menu_download
        else -> R.drawable.ic_menu_chevron
    }

    /** [onDeleted] runs once the folder is gone, e.g. to leave its screen. */
    @JvmOverloads
    fun folderMenu(folder: PlaylistFolder, onDeleted: (() -> Unit)? = null) {
        val inside = viewModel.library.value?.allPlaylistsIn(folder.id).orEmpty()
        val sheet = OptionsSheet(context).header(folder.name,
            context.getString(R.string.playlist_folder_kind, context.resources.getQuantityString(R.plurals.playlist_count, inside.size, inside.size)),
            folderCovers = inside.take(4).map { it.coverArtId })
        if (!NetworkUtil.isServerUnreachable()) sheet.tile(R.string.menu_download_all_button, R.drawable.ic_menu_download) { downloadFolder(folder) }
        sheet.tile(if (folder.pinned) R.string.playlist_unpin else R.string.playlist_pin, if (folder.pinned) R.drawable.ic_menu_unpin else R.drawable.ic_menu_pin) {
            val pinned = !folder.pinned
            viewModel.background { folders.setPinned(folder.id, pinned) }
            snackbar(context.getString(if (pinned) R.string.playlist_pinned else R.string.playlist_unpinned, folder.name)) {
                viewModel.background { folders.setPinned(folder.id, !pinned) }
            }
        }
        sheet.row(R.string.playlist_folder_rename, R.drawable.ic_menu_edit) {
            PlaylistFolderEditorDialog(folder.name) { name ->
                viewModel.background { folders.renameFolder(folder.id, name) }
            }.show(fragment.parentFragmentManager, null)
        }
        sheet.row(R.string.playlist_move_to_folder_ellipsis, R.drawable.ic_menu_folder) { moveFolder(folder) }
        sheet.group()
        sheet.row(R.string.playlist_folder_delete, R.drawable.ic_menu_trash, danger = true) { confirmDeleteFolder(folder, onDeleted) }
        sheet.show()
    }

    // Pins and folders

    private fun pinPlaylist(playlist: Playlist, pinned: Boolean) {
        viewModel.setPinned(playlist, pinned)
        snackbar(context.getString(if (pinned) R.string.playlist_pinned else R.string.playlist_unpinned, playlist.name)) {
            viewModel.setPinned(playlist, !pinned)
        }
    }

    fun movePlaylist(playlist: Playlist) {
        val library = viewModel.library.value ?: return
        val from = library.folderOf(playlist.id)
        PlaylistFolderChooserDialog(library.folders, from, emptySet()) { to ->
            if (to == from) return@PlaylistFolderChooserDialog
            viewModel.background { folders.movePlaylistToFolder(playlist.id, to) }
            snackbar(movedMessage(playlist.name, to)) {
                viewModel.background { folders.movePlaylistToFolder(playlist.id, from) }
            }
        }.show(fragment.parentFragmentManager, null)
    }

    private fun moveFolder(folder: PlaylistFolder) {
        val library = viewModel.library.value ?: return
        val from = folder.parentId
        // The folder itself and everything inside it can't be where it goes.
        PlaylistFolderChooserDialog(library.folders, from, library.subtree(folder.id)) { to ->
            if (to == from) return@PlaylistFolderChooserDialog
            viewModel.background {
                if (folders.moveFolder(folder.id, to)) {
                    main.post {
                        snackbar(movedMessage(folder.name, to)) {
                            viewModel.background { folders.moveFolder(folder.id, from) }
                        }
                    }
                }
            }
        }.show(fragment.parentFragmentManager, null)
    }

    private fun movedMessage(name: String?, to: Long?): String {
        val target = to?.let { viewModel.library.value?.folder(it)?.name } ?: context.getString(R.string.playlist_folder_root)
        return context.getString(R.string.playlist_moved_to, name, target)
    }

    fun newFolder(parentId: Long?) {
        PlaylistFolderEditorDialog(null) { name ->
            viewModel.background { folders.createFolder(name, parentId) }
        }.show(fragment.parentFragmentManager, null)
    }

    private fun downloadFolder(folder: PlaylistFolder) {
        val inside = viewModel.library.value?.allPlaylistsIn(folder.id).orEmpty()
        inside.forEach { PlaylistTracks.download(context, it) }
        snackbar(context.getString(R.string.playlist_download_started, folder.name))
    }

    private fun confirmDeleteFolder(folder: PlaylistFolder, onDeleted: (() -> Unit)?) {
        val library = viewModel.library.value ?: return
        val inside = library.allPlaylistsIn(folder.id)
        val canDeletePlaylists = !NetworkUtil.isServerUnreachable() && inside.any(library::isMine)
        val options = listOfNotNull(
            context.getString(R.string.playlist_folder_delete_keep),
            context.getString(R.string.playlist_folder_delete_all).takeIf { canDeletePlaylists },
        ).toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.playlist_folder_delete_title, folder.name))
            .setItems(options) { _, which ->
                if (which == 0) {
                    viewModel.background {
                        val snapshot = folders.deleteFolderKeepingContents(folder.id) ?: return@background
                        main.post {
                            onDeleted?.invoke()
                            snackbar(context.getString(R.string.playlist_folder_deleted, folder.name)) {
                                viewModel.background { folders.restore(snapshot) }
                            }
                        }
                    }
                } else {
                    confirmDeleteFolderAndPlaylists(folder, onDeleted)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Deletes the folder tree and the user's own playlists in it; other people's go back to the top level. */
    private fun confirmDeleteFolderAndPlaylists(folder: PlaylistFolder, onDeleted: (() -> Unit)?) {
        val library = viewModel.library.value ?: return
        val mine = library.allPlaylistsIn(folder.id).filter(library::isMine)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.playlist_folder_delete_all)
            .setMessage(context.resources.getQuantityString(R.plurals.playlist_folder_delete_all_confirm, mine.size, mine.size))
            .setPositiveButton(R.string.menu_delete) { _, _ ->
                viewModel.background {
                    folders.deleteFolderTree(folder.id)
                    main.post {
                        mine.forEach { viewModel.deletePlaylist(it.id) }
                        onDeleted?.invoke()
                        snackbar(context.getString(R.string.playlist_folder_deleted, folder.name))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Playlists

    /** The edit page: name, description, reorder and remove songs. */
    fun edit(playlist: Playlist) {
        fragment.findNavController().navigate(R.id.playlistEditFragment, Bundle().apply { putParcelable(Constants.PLAYLIST_OBJECT, playlist) })
    }

    fun confirmRemoveDownloads(playlist: Playlist, done: Runnable? = null) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.playlist_remove_downloads)
            .setMessage(R.string.playlist_remove_downloads_confirm)
            .setPositiveButton(R.string.playlist_editor_dialog_neutral_button) { _, _ ->
                PlaylistTracks.removeDownloads(context, playlist.id, done)
            }
            .setNegativeButton(R.string.playlist_editor_dialog_negative_button, null)
            .show()
    }

    fun confirmDeletePlaylist(playlist: Playlist, onDeleted: (() -> Unit)?) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.menu_delete)
            .setMessage(context.getString(R.string.playlist_delete_confirm, playlist.name))
            .setPositiveButton(R.string.menu_delete) { _, _ ->
                viewModel.deletePlaylist(playlist.id)
                onDeleted?.invoke()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun share(playlist: Playlist) {
        val share = SharingRepository().createShare(playlist.id, playlist.name, null)
        share.observe(fragment.viewLifecycleOwner) { shared ->
            if (!fragment.isAdded) return@observe
            if (shared?.url == null) {
                Toast.makeText(context, R.string.playlist_share_failed, Toast.LENGTH_SHORT).show()
                return@observe
            }
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shared.url)
            fragment.startActivity(Intent.createChooser(send, playlist.name))
        }
    }

    /** A short message, with Undo when [undo] is given. */
    fun snackbar(message: String, undo: (() -> Unit)? = null) = snackbarOn(fragment, message, undo)

    companion object {
        /** A message above the dock, with Undo when [undo] is given. */
        fun snackbarOn(fragment: Fragment, message: String, undo: (() -> Unit)? = null) {
            val view = fragment.view ?: return
            val bar = Snackbar.make(view, message, Snackbar.LENGTH_LONG)
            if (undo != null) bar.setAction(R.string.playlist_undo) { undo() }
            (fragment.activity as? MainActivity)?.let { bar.setAnchorView(it.bind.navigationDock.dockCard) }
            bar.show()
        }
    }
}
