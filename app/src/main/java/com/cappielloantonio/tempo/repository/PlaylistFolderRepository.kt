package com.cappielloantonio.tempo.repository

import androidx.annotation.OptIn
import androidx.lifecycle.LiveData
import androidx.media3.common.util.UnstableApi
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry

/** Playlist folders. Every call touches the database, so run them off the main thread. */
@OptIn(UnstableApi::class)
class PlaylistFolderRepository {

    private val db = AppDatabase.getInstance()
    private val dao = db.playlistFolderDao()

    /** What deleting a folder (keeping its contents) changed, so Undo can put it back. */
    data class Snapshot(
        val folder: PlaylistFolder,
        val childFolders: List<PlaylistFolder>,
        val entries: List<PlaylistFolderEntry>,
    )

    fun getAllFolders(): LiveData<List<PlaylistFolder>> = dao.getAllFolders()

    fun getAllEntries(): LiveData<List<PlaylistFolderEntry>> = dao.getAllEntries()

    fun getAllFoldersSync(): List<PlaylistFolder> = dao.getAllFoldersSync()

    fun getFolderById(id: Long): PlaylistFolder? = dao.getFolderById(id)

    fun getFolderOf(playlistId: String): Long? = dao.getEntryForPlaylist(playlistId)?.folderId

    fun createFolder(name: String, parentId: Long?): Long =
        dao.insertFolder(PlaylistFolder(name = name, parentId = parentId, sortOrder = dao.getChildFolderCount(parentId)))

    fun renameFolder(folderId: Long, newName: String) {
        dao.getFolderById(folderId)?.let { dao.updateFolder(it.copy(name = newName)) }
    }

    fun setPinned(folderId: Long, pinned: Boolean) {
        dao.getFolderById(folderId)?.let { dao.updateFolder(it.copy(pinned = pinned)) }
    }

    /** Moves the folder into [parentId] (null = top level), unless that is the folder itself or below it. */
    fun moveFolder(folderId: Long, parentId: Long?): Boolean {
        val folder = dao.getFolderById(folderId) ?: return false
        var cursor = parentId
        while (cursor != null) {
            if (cursor == folderId) return false
            cursor = dao.getFolderById(cursor)?.parentId
        }
        dao.updateFolder(folder.copy(parentId = parentId, sortOrder = dao.getChildFolderCount(parentId)))
        return true
    }

    /** Puts the playlist in [folderId], last; null takes it back to the top level. */
    fun movePlaylistToFolder(playlistId: String, folderId: Long?) {
        if (folderId == null) {
            dao.removePlaylistFromFolder(playlistId)
        } else if (dao.getEntryForPlaylist(playlistId)?.folderId != folderId) {
            dao.assignPlaylist(PlaylistFolderEntry(playlistId, folderId, dao.getPlaylistCountInFolder(folderId)))
        }
    }

    /** The folder's saved order after a drag in edit mode. */
    fun saveOrder(folders: List<PlaylistFolder>, entries: List<PlaylistFolderEntry>) {
        db.runInTransaction {
            dao.updateFolders(folders)
            dao.assignPlaylists(entries)
        }
    }

    /** Deletes the folder, moving what was in it up to the folder's parent. */
    fun deleteFolderKeepingContents(folderId: Long): Snapshot? {
        var snapshot: Snapshot? = null
        db.runInTransaction {
            val folder = dao.getFolderById(folderId) ?: return@runInTransaction
            val children = dao.getChildFoldersSync(folderId)
            val entries = dao.getAllEntriesSync().filter { it.folderId == folderId }
            dao.updateFolders(children.map { it.copy(parentId = folder.parentId) })
            entries.forEach { movePlaylistToFolder(it.playlistId, folder.parentId) }
            dao.deleteFolder(folder)
            snapshot = Snapshot(folder, children, entries)
        }
        return snapshot
    }

    fun restore(snapshot: Snapshot) {
        db.runInTransaction {
            dao.insertFolders(listOf(snapshot.folder))
            dao.updateFolders(snapshot.childFolders)
            dao.assignPlaylists(snapshot.entries)
        }
    }

    /**
     * Deletes the folder and every folder inside it. Returns the playlists that were in them,
     * now back at the top level, for the caller to delete.
     */
    fun deleteFolderTree(folderId: Long): List<String> {
        val removed = ArrayList<String>()
        db.runInTransaction {
            val all = dao.getAllFoldersSync()
            val tree = LinkedHashSet<Long>()
            fun walk(id: Long) {
                if (!tree.add(id)) return
                all.filter { it.parentId == id }.forEach { walk(it.id) }
            }
            walk(folderId)
            dao.getAllEntriesSync().filter { it.folderId in tree }.forEach {
                removed += it.playlistId
                dao.removePlaylistFromFolder(it.playlistId)
            }
            // Order doesn't matter: a child of a deleted folder is only set to the top level, then deleted too.
            all.filter { it.id in tree }.forEach(dao::deleteFolder)
        }
        return removed
    }
}
