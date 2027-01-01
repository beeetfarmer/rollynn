package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.subsonic.models.Playlist

enum class PlaylistFilter { ALL, FOLDERS, PLAYLISTS, DOWNLOADED }

enum class PlaylistSort(val label: Int) {
    UPDATED(R.string.playlist_sort_updated),
    ADDED(R.string.playlist_sort_added),
    NAME(R.string.playlist_sort_name),
    CREATOR(R.string.playlist_sort_creator),
}

/** One row of the Playlists tab or of a folder screen. */
sealed interface LibraryRow {
    /** The Liked Songs and Downloads tiles; [likedCount] is null until known. */
    data class Tiles(val likedCount: Int?, val downloadedCount: Int, val downloadedBytes: Long) : LibraryRow
    /** The search bar. Always equal to itself, so typing never rebinds it. */
    object Search : LibraryRow
    data class Controls(val sort: PlaylistSort, val grid: Boolean) : LibraryRow
    data class Header(val title: Int) : LibraryRow
    data class Folder(val folder: PlaylistFolder, val playlistCount: Int, val covers: List<String?>) : LibraryRow
    data class Item(val playlist: Playlist, val pinned: Boolean, val downloaded: Boolean, val mine: Boolean) : LibraryRow
    object AddPlaylists : LibraryRow
    /** "Nothing here yet", with [hint] below. */
    data class Empty(val hint: Int) : LibraryRow
}

/**
 * The user's playlists arranged in their folders. Offline, [playlists] holds only the downloaded
 * ones, and folders with none of those inside are hidden; nothing about the folders is changed.
 */
class PlaylistLibrary(
    val folders: List<PlaylistFolder>,
    val entries: List<PlaylistFolderEntry>,
    val playlists: List<Playlist>,
    val pinnedIds: Set<String>,
    val downloadedIds: Set<String>,
    val user: String?,
    val offline: Boolean,
) {
    private val folderById = folders.associateBy { it.id }
    private val entryByPlaylist = entries.associateBy { it.playlistId }

    fun folder(id: Long): PlaylistFolder? = folderById[id]

    /** The folder holding [playlistId], or null at the top level (also when its folder is gone). */
    fun folderOf(playlistId: String): Long? = entryByPlaylist[playlistId]?.folderId?.takeIf { it in folderById }

    fun isMine(playlist: Playlist): Boolean =
        playlist.owner == null || user == null || playlist.owner.equals(user, ignoreCase = true)

    fun item(playlist: Playlist) = LibraryRow.Item(
        playlist, playlist.id in pinnedIds, playlist.id in downloadedIds, isMine(playlist),
    )

    /** The folders directly in [parentId] (null = top level), in their saved order. */
    fun childFolders(parentId: Long?): List<PlaylistFolder> =
        folders.filter { it.parentId == parentId }.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))

    /** The playlists directly in [folderId] (null = top level), in their saved order. */
    fun playlistsIn(folderId: Long?): List<Playlist> =
        playlists.filter { folderOf(it.id) == folderId }.sortedBy { entryByPlaylist[it.id]?.sortOrder ?: 0 }

    /** [folderId] and every folder below it. */
    fun subtree(folderId: Long): Set<Long> {
        val seen = LinkedHashSet<Long>()
        fun walk(id: Long) {
            if (!seen.add(id)) return // a cycle in old data must not loop forever
            folders.filter { it.parentId == id }.forEach { walk(it.id) }
        }
        walk(folderId)
        return seen
    }

    /** Every playlist in [folderId] and its sub-folders, in the order shown: sub-folders first. */
    fun allPlaylistsIn(folderId: Long): List<Playlist> {
        val seen = HashSet<Long>()
        val out = ArrayList<Playlist>()
        fun walk(id: Long) {
            if (!seen.add(id)) return
            childFolders(id).forEach { walk(it.id) }
            out += playlistsIn(id)
        }
        walk(folderId)
        return out
    }

    /** Whether [folderId] may go into [target] (null = top level): never into itself or below itself. */
    fun canMoveFolder(folderId: Long, target: Long?): Boolean = target == null || target !in subtree(folderId)

    fun isVisible(folder: PlaylistFolder) = !offline || allPlaylistsIn(folder.id).isNotEmpty()

    fun folderRow(folder: PlaylistFolder): LibraryRow.Folder {
        val inside = allPlaylistsIn(folder.id)
        return LibraryRow.Folder(folder, inside.size, inside.take(4).map { it.coverArtId })
    }

    /** Total length of everything in the folder, in seconds. */
    fun durationOf(folderId: Long): Long = allPlaylistsIn(folderId).sumOf { it.duration }

    /** The Playlists tab's folder and playlist rows; a [query] searches inside folders too. */
    fun rows(filter: PlaylistFilter, sort: PlaylistSort, query: String, withHeaders: Boolean): List<LibraryRow> {
        val q = query.trim().lowercase()
        fun matches(name: String?) = q.isEmpty() || name?.lowercase()?.contains(q) == true

        val shownFolders = when (filter) {
            PlaylistFilter.ALL, PlaylistFilter.FOLDERS -> if (q.isEmpty()) childFolders(null) else folders
            else -> emptyList()
        }.filter { matches(it.name) && isVisible(it) }.sortedWith(folderOrder(sort))

        val shownPlaylists = when (filter) {
            PlaylistFilter.ALL -> if (q.isEmpty()) playlistsIn(null) else playlists
            PlaylistFilter.FOLDERS -> emptyList()
            PlaylistFilter.PLAYLISTS -> playlists
            PlaylistFilter.DOWNLOADED -> playlists.filter { it.id in downloadedIds }
        }.filter { matches(it.name) }.sortedWith(playlistOrder(sort))

        return buildList {
            if (shownFolders.isNotEmpty()) {
                if (withHeaders) add(LibraryRow.Header(R.string.playlist_section_folders))
                shownFolders.forEach { add(folderRow(it)) }
            }
            if (shownPlaylists.isNotEmpty()) {
                if (withHeaders) add(LibraryRow.Header(R.string.playlist_section_playlists))
                shownPlaylists.forEach { add(item(it)) }
            }
        }
    }

    /** A folder screen's rows, in the folder's own order: sub-folders, then playlists. */
    fun folderContents(folderId: Long): List<LibraryRow> =
        childFolders(folderId).filter(::isVisible).map(::folderRow) + playlistsIn(folderId).map(::item)

    /** Pinned first, then by [sort]. Folders have no owner or update time, so those sort by name / creation. */
    private fun folderOrder(sort: PlaylistSort): Comparator<PlaylistFolder> {
        val pinnedFirst = compareByDescending<PlaylistFolder> { it.pinned }
        return when (sort) {
            PlaylistSort.UPDATED, PlaylistSort.ADDED -> pinnedFirst.thenByDescending { it.createdAt }
            PlaylistSort.NAME, PlaylistSort.CREATOR -> pinnedFirst
        }.thenBy { it.name.lowercase() }
    }

    private fun playlistOrder(sort: PlaylistSort): Comparator<Playlist> {
        val pinnedFirst = compareByDescending<Playlist> { it.id in pinnedIds }
        val name = compareBy<Playlist> { it.name?.lowercase() ?: "" }
        // Playlists known only from downloads have no dates; they go last.
        val ordered = when (sort) {
            PlaylistSort.UPDATED -> pinnedFirst.thenByDescending { it.changed?.time ?: Long.MIN_VALUE }
            PlaylistSort.ADDED -> pinnedFirst.thenByDescending { it.created?.time ?: Long.MIN_VALUE }
            PlaylistSort.CREATOR -> pinnedFirst.thenBy { it.owner?.lowercase() ?: "" }
            PlaylistSort.NAME -> pinnedFirst
        }
        return ordered.then(name)
    }

    /**
     * The saved order for a folder's rows after a drag: folders and entries renumbered by their
     * new place. Entries hidden offline keep theirs.
     */
    fun reordered(folderId: Long, rows: List<LibraryRow>): Pair<List<PlaylistFolder>, List<PlaylistFolderEntry>> {
        val newFolders = ArrayList<PlaylistFolder>()
        val newEntries = ArrayList<PlaylistFolderEntry>()
        rows.forEachIndexed { index, row ->
            when (row) {
                is LibraryRow.Folder -> newFolders += row.folder.copy(sortOrder = index)
                is LibraryRow.Item -> newEntries += PlaylistFolderEntry(row.playlist.id, folderId, index)
                else -> Unit
            }
        }
        return newFolders to newEntries
    }
}
