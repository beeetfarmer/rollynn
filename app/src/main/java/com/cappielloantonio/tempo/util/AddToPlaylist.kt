package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.subsonic.models.Playlist

/** Where songs can go on the Add to Playlist screen: one of the user's playlists, or one made there. */
data class AddTarget(
    val key: String,
    val name: String,
    val coverArtId: String?,
    val songCount: Int,
    val isNew: Boolean = false,
)

/** How much of what's being added a playlist has already. */
sealed interface Containment {
    object Unknown : Containment
    object None : Containment
    data class Some(val count: Int, val of: Int) : Containment
    object All : Containment
}

sealed interface AddRow {
    val key: String

    data class Folder(
        val folder: PlaylistFolder,
        val depth: Int,
        val playlistCount: Int,
        val covers: List<String?>,
        val expanded: Boolean,
    ) : AddRow {
        override val key get() = "f${folder.id}"
    }

    data class Item(
        val target: AddTarget,
        val depth: Int,
        val containment: Containment,
        /** Ticked: picked, or already holding everything (and so not pickable). */
        val checked: Boolean,
        val selected: Boolean,
        val enabled: Boolean,
    ) : AddRow {
        override val key get() = target.key
    }
}

/**
 * The Add to Playlist screen's lists, worked out from what the user has: only playlists they can
 * change (their own, not read-only), arranged in their folders; a flat list while searching.
 */
class AddToPlaylist(
    private val library: PlaylistLibrary,
    private val songIds: List<String>,
    /** Per playlist, which of [songIds] it already holds; missing while not yet known. */
    private val contained: Map<String, Set<String>>,
    private val allowDuplicates: Boolean,
    private val selected: Set<String>,
    private val expanded: Set<Long>,
    private val query: String,
    /** Playlists made on this screen, newest first. */
    private val created: List<AddTarget>,
    /** Playlists last added to, most recent first. */
    private val recentIds: List<String>,
) {
    private val editable: List<Playlist> = library.playlists.filter(::canEdit)
    private val editableIds = editable.map { it.id }.toSet()

    fun canEdit(playlist: Playlist) = library.isMine(playlist) && playlist.readonly != true

    val searching get() = query.isNotBlank()

    fun target(p: Playlist) = AddTarget(p.id, p.name.orEmpty(), p.coverArtId, p.songCount)

    fun containment(key: String): Containment {
        if (songIds.isEmpty()) return Containment.None
        val has = contained[key] ?: return if (created.any { it.key == key }) Containment.None else Containment.Unknown
        val count = songIds.count { it in has }
        return when (count) {
            0 -> Containment.None
            songIds.size -> Containment.All
            else -> Containment.Some(count, songIds.size)
        }
    }

    /** Pickable unless it holds everything already and duplicates aren't allowed. */
    fun canSelect(key: String) = allowDuplicates || containment(key) != Containment.All

    fun item(target: AddTarget, depth: Int): AddRow.Item {
        val containment = containment(target.key)
        val enabled = allowDuplicates || containment != Containment.All
        val isSelected = target.key in selected && enabled
        return AddRow.Item(target, depth, containment, isSelected || !enabled, isSelected, enabled)
    }

    /** The playlists to show in the "Recently updated" row: last used first, then the latest changed. */
    fun recents(limit: Int = 8): List<AddRow.Item> {
        if (searching) return emptyList()
        val byId = editable.associateBy { it.id }
        val used = recentIds.mapNotNull(byId::get)
        val changed = editable.filter { it !in used }.sortedByDescending { it.changed?.time ?: 0L }
        return (created.map { item(it, 0) } + (used + changed).map { item(target(it), 0) }).take(limit)
    }

    fun rows(): List<AddRow> {
        if (searching) {
            val q = LikedSongs.normalize(query.trim())
            val found = created.filter { LikedSongs.normalize(it.name).contains(q) } +
                editable.sortedBy { it.name.orEmpty().lowercase() }
                    .filter { LikedSongs.normalize(it.name).contains(q) }.map(::target)
            return found.map { item(it, 0) }
        }
        val out = ArrayList<AddRow>()
        fun walk(folderId: Long?, depth: Int) {
            library.childFolders(folderId).forEach { f ->
                val inside = library.allPlaylistsIn(f.id).filter { it.id in editableIds }
                if (inside.isEmpty()) return@forEach
                val open = f.id in expanded
                out += AddRow.Folder(f, depth, inside.size, mosaic(inside.map { it.coverArtId }), open)
                if (open) walk(f.id, depth + 1)
            }
            val here = library.playlistsIn(folderId).filter { it.id in editableIds }
            val ordered = if (folderId == null) recentFirst(here) else here
            ordered.forEach { out += item(target(it), depth) }
        }
        created.forEach { out += item(it, 0) }
        walk(null, 0)
        return out
    }

    /** At the top level the two playlists last added to come first, then the rest by name. */
    private fun recentFirst(list: List<Playlist>): List<Playlist> {
        val recent = recentIds.take(2)
        return list.sortedWith(compareBy<Playlist>({ recent.indexOf(it.id).let { i -> if (i < 0) recent.size else i } }, { it.name.orEmpty().lowercase() }))
    }

    /** Four cells for the folder's mosaic, repeating covers when there are fewer. */
    private fun mosaic(covers: List<String?>): List<String?> =
        if (covers.isEmpty()) emptyList() else List(4) { covers[it % covers.size] }

    companion object {
        /**
         * Where songs just added sit at the end of a playlist: the indexes of [added] as the last
         * entries of [entries], or nothing when the end doesn't match (it changed since).
         */
        @JvmStatic
        fun trailingIndexes(entries: List<String>, added: List<String>): List<Int> {
            if (added.isEmpty() || added.size > entries.size) return emptyList()
            val start = entries.size - added.size
            return if (entries.subList(start, entries.size) == added) (start until entries.size).toList() else emptyList()
        }
    }
}
