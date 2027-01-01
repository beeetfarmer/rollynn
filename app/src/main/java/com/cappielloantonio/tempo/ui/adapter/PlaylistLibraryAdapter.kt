package com.cappielloantonio.tempo.ui.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ItemPlaylistControlsBinding
import com.cappielloantonio.tempo.databinding.ItemPlaylistEmptyBinding
import com.cappielloantonio.tempo.databinding.ItemPlaylistGridBinding
import com.cappielloantonio.tempo.databinding.ItemPlaylistRowBinding
import com.cappielloantonio.tempo.databinding.ItemPlaylistTilesBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.LibraryRow
import com.cappielloantonio.tempo.util.SearchSections

/**
 * Rows of the Playlists tab and of a folder screen, as a list or a two-column grid. [searchBar] is
 * the one view shown for [LibraryRow.Search]; never rebound, it keeps its text when scrolled away.
 */
class PlaylistLibraryAdapter(private val listener: Listener, private val searchBar: View? = null) :
    ListAdapter<LibraryRow, RecyclerView.ViewHolder>(DIFF) {

    interface Listener {
        fun onPlaylist(row: LibraryRow.Item)
        fun onPlaylistMore(row: LibraryRow.Item, anchor: View)
        fun onFolder(row: LibraryRow.Folder)
        fun onFolderMore(row: LibraryRow.Folder, anchor: View)
        fun onLiked() {}
        fun onDownloads() {}
        fun onSort(anchor: View) {}
        fun onLayout(grid: Boolean) {}
        fun onAddPlaylists() {}
        fun onRemove(row: LibraryRow) {}
        fun onStartDrag(holder: RecyclerView.ViewHolder) {}
        fun onMoveBy(row: LibraryRow, delta: Int) {}
    }

    /** Folders and playlists as two-column cells instead of rows. */
    var grid = false
        @SuppressLint("NotifyDataSetChanged") set(value) {
            if (field != value) { field = value; notifyDataSetChanged() }
        }

    /** The folder screen's edit mode: remove buttons and drag handles instead of ⋯ and chevrons. */
    var editing = false
        @SuppressLint("NotifyDataSetChanged") set(value) {
            if (field != value) { field = value; notifyDataSetChanged() }
        }

    /** Inside a folder playlists show their length rather than "Playlist" and their owner. */
    var inFolder = false

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is LibraryRow.Tiles -> TILES
        is LibraryRow.Search -> SEARCH
        is LibraryRow.Controls -> CONTROLS
        is LibraryRow.Header -> HEADER
        is LibraryRow.AddPlaylists -> ADD
        is LibraryRow.Empty -> EMPTY
        is LibraryRow.Folder, is LibraryRow.Item -> if (grid) GRID else ROW
    }

    /** Whether the row at [position] takes a single grid column. */
    fun isCell(position: Int) = getItemViewType(position) == GRID

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TILES -> Holder(ItemPlaylistTilesBinding.inflate(inflater, parent, false).root)
            SEARCH -> Holder(searchBar!!)
            CONTROLS -> Holder(ItemPlaylistControlsBinding.inflate(inflater, parent, false).root)
            EMPTY -> Holder(ItemPlaylistEmptyBinding.inflate(inflater, parent, false).root)
            HEADER -> Holder(inflater.inflate(R.layout.item_playlist_header, parent, false))
            ADD -> Holder(inflater.inflate(R.layout.item_playlist_add, parent, false))
            GRID -> GridHolder(ItemPlaylistGridBinding.inflate(inflater, parent, false))
            else -> RowHolder(ItemPlaylistRowBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = getItem(position)
        when (holder) {
            is RowHolder -> holder.bind(row)
            is GridHolder -> holder.bind(row)
            else -> bindSimple(holder.itemView, row)
        }
    }

    private fun bindSimple(view: View, row: LibraryRow) {
        val context = view.context
        when (row) {
            is LibraryRow.Header -> (view as TextView).setText(row.title)
            is LibraryRow.Empty -> ItemPlaylistEmptyBinding.bind(view).emptyHint.setText(row.hint)
            is LibraryRow.AddPlaylists -> view.setOnClickListener { listener.onAddPlaylists() }
            is LibraryRow.Tiles -> with(ItemPlaylistTilesBinding.bind(view)) {
                tileLikedCount.text = row.likedCount?.let { songs(context, it) } ?: ""
                tileDownloadsCount.text = row.downloadedCount?.let {
                    SearchSections.joined(
                        context.resources.getQuantityString(R.plurals.playlist_count, it, it),
                        if (row.downloadedBytes > 0) Formatter.formatShortFileSize(context, row.downloadedBytes) else null,
                    )
                } ?: ""
                tileLiked.contentDescription = SearchSections.joined(context.getString(R.string.playlist_tile_liked), tileLikedCount.text.toString())
                tileDownloads.contentDescription = SearchSections.joined(context.getString(R.string.playlist_tile_downloads), tileDownloadsCount.text.toString())
                tileLiked.setOnClickListener { listener.onLiked() }
                tileDownloads.setOnClickListener { listener.onDownloads() }
            }
            is LibraryRow.Controls -> with(ItemPlaylistControlsBinding.bind(view)) {
                controlsSort.setText(row.sort.label)
                controlsSort.contentDescription = context.getString(R.string.playlist_sort_description, context.getString(row.sort.label))
                controlsSort.setOnClickListener { listener.onSort(it) }
                val on = com.cappielloantonio.tempo.util.UIUtil.getThemeColor(context, com.google.android.material.R.attr.colorOnSurface)
                val off = androidx.core.graphics.ColorUtils.setAlphaComponent(on, 153)
                controlsList.isSelected = !row.grid
                controlsGrid.isSelected = row.grid
                controlsList.setColorFilter(if (row.grid) off else on)
                controlsGrid.setColorFilter(if (row.grid) on else off)
                controlsList.setOnClickListener { listener.onLayout(false) }
                controlsGrid.setOnClickListener { listener.onLayout(true) }
            }
            else -> Unit
        }
    }

    private class Holder(view: View) : RecyclerView.ViewHolder(view)

    inner class RowHolder(private val b: ItemPlaylistRowBinding) : RecyclerView.ViewHolder(b.root) {
        @SuppressLint("ClickableViewAccessibility")
        fun bind(row: LibraryRow) {
            val context = b.root.context
            b.rowRemove.isVisible = editing
            b.rowDrag.isVisible = editing
            b.rowDrag.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) listener.onStartDrag(this)
                false
            }
            b.rowRemove.setOnClickListener { listener.onRemove(row) }
            when (row) {
                is LibraryRow.Folder -> {
                    b.rowCover.isVisible = false
                    b.rowFolderArt.isVisible = true
                    b.rowFolderArt.setCovers(row.covers)
                    b.rowTitleIcon.isVisible = true
                    b.rowTitleIcon.setImageResource(if (row.folder.pinned) R.drawable.ic_pin else R.drawable.ic_folder)
                    b.rowTitle.text = row.folder.name
                    b.rowDownloaded.isVisible = false
                    b.rowSubtitle.text = context.getString(R.string.playlist_folder_kind, playlists(context, row.playlistCount))
                    b.rowMore.isVisible = false
                    b.rowChevron.isVisible = !editing
                    b.root.setOnClickListener { if (!editing) listener.onFolder(row) }
                    b.root.setOnLongClickListener { listener.onFolderMore(row, b.rowTitle); true }
                    b.root.contentDescription = folderDescription(context, row)
                    b.rowRemove.contentDescription = context.getString(R.string.playlist_remove_from_folder_named, row.folder.name)
                }
                is LibraryRow.Item -> {
                    b.rowCover.isVisible = true
                    b.rowFolderArt.isVisible = false
                    CustomGlideRequest.Builder.from(context, row.playlist.coverArtId, CustomGlideRequest.ResourceType.Playlist)
                        .build().into(b.rowCover)
                    b.rowTitleIcon.isVisible = row.pinned
                    b.rowTitleIcon.setImageResource(R.drawable.ic_pin)
                    b.rowTitle.text = row.playlist.name
                    b.rowDownloaded.isVisible = row.downloaded
                    b.rowSubtitle.text = if (inFolder) {
                        SearchSections.joined(songs(context, row.playlist.songCount), duration(context, row.playlist.duration))
                    } else {
                        SearchSections.joined(context.getString(R.string.playlist_kind), songs(context, row.playlist.songCount), owner(context, row))
                    }
                    b.rowMore.isVisible = !editing
                    b.rowChevron.isVisible = false
                    b.rowMore.contentDescription = context.getString(R.string.playlist_more_options, row.playlist.name)
                    b.rowMore.setOnClickListener { listener.onPlaylistMore(row, it) }
                    b.root.setOnClickListener { if (!editing) listener.onPlaylist(row) }
                    b.root.setOnLongClickListener { listener.onPlaylistMore(row, b.rowMore); true }
                    b.root.contentDescription = playlistDescription(context, row)
                    b.rowRemove.contentDescription = context.getString(R.string.playlist_remove_from_folder_named, row.playlist.name)
                }
                else -> Unit
            }
            // TalkBack users can't drag, so edit mode offers moving up and down instead.
            ViewCompat.removeAccessibilityAction(b.root, R.id.playlist_action_move_up)
            ViewCompat.removeAccessibilityAction(b.root, R.id.playlist_action_move_down)
            if (editing) {
                ViewCompat.replaceAccessibilityAction(b.root,
                    androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.playlist_action_move_up, context.getString(R.string.playlist_move_up)), context.getString(R.string.playlist_move_up)) { _, _ -> listener.onMoveBy(row, -1); true }
                ViewCompat.replaceAccessibilityAction(b.root,
                    androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.playlist_action_move_down, context.getString(R.string.playlist_move_down)), context.getString(R.string.playlist_move_down)) { _, _ -> listener.onMoveBy(row, 1); true }
            }
        }
    }

    inner class GridHolder(private val b: ItemPlaylistGridBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(row: LibraryRow) {
            val context = b.root.context
            when (row) {
                is LibraryRow.Folder -> {
                    b.gridFolderArt.isVisible = true
                    b.gridCoverFrame.isVisible = false
                    b.gridFolderArt.setCovers(row.covers)
                    b.gridTitleIcon.isVisible = true
                    b.gridTitleIcon.setImageResource(if (row.folder.pinned) R.drawable.ic_pin else R.drawable.ic_folder)
                    b.gridTitle.text = row.folder.name
                    b.gridSubtitle.text = playlists(context, row.playlistCount)
                    b.root.setOnClickListener { listener.onFolder(row) }
                    b.root.setOnLongClickListener { listener.onFolderMore(row, b.gridTitle); true }
                    b.root.contentDescription = folderDescription(context, row)
                }
                is LibraryRow.Item -> {
                    b.gridFolderArt.isVisible = false
                    b.gridCoverFrame.isVisible = true
                    CustomGlideRequest.Builder.from(context, row.playlist.coverArtId, CustomGlideRequest.ResourceType.Playlist)
                        .build().into(b.gridCover)
                    b.gridTitleIcon.isVisible = row.pinned
                    b.gridTitleIcon.setImageResource(R.drawable.ic_pin)
                    b.gridTitle.text = row.playlist.name
                    b.gridSubtitle.text = SearchSections.joined(songs(context, row.playlist.songCount), owner(context, row))
                    b.root.setOnClickListener { listener.onPlaylist(row) }
                    b.root.setOnLongClickListener { listener.onPlaylistMore(row, b.gridTitle); true }
                    b.root.contentDescription = playlistDescription(context, row)
                }
                else -> Unit
            }
        }
    }

    companion object {
        const val TILES = 0
        const val CONTROLS = 1
        const val HEADER = 2
        const val ROW = 3
        const val GRID = 4
        const val ADD = 5
        const val EMPTY = 6
        const val SEARCH = 7

        /** "today", "yesterday", "3 days ago". */
        fun ago(context: Context, time: Long, now: Long = System.currentTimeMillis()): String =
            android.text.format.DateUtils.getRelativeTimeSpanString(time, now, android.text.format.DateUtils.DAY_IN_MILLIS)
                .toString().lowercase(context.resources.configuration.locales[0])

        fun songs(context: Context, count: Int): String =
            context.resources.getQuantityString(R.plurals.playlist_song_count_label, count, count)

        fun playlists(context: Context, count: Int): String =
            context.resources.getQuantityString(R.plurals.playlist_count, count, count)

        /** "You", or "by <owner>". */
        fun owner(context: Context, row: LibraryRow.Item): String? = when {
            row.mine -> context.getString(R.string.playlist_owner_you)
            else -> row.playlist.owner?.let { context.getString(R.string.playlist_owner_by, it) }
        }

        /** "2 hr 41 min", or "41 min" under an hour; [seconds] as the server gives them. */
        @JvmStatic
        fun duration(context: Context, seconds: Long): String? {
            if (seconds <= 0) return null
            val minutes = seconds / 60
            return if (minutes >= 60) context.getString(R.string.playlist_duration_hours, minutes / 60, minutes % 60)
            else context.getString(R.string.playlist_duration_minutes, maxOf(1, minutes))
        }

        fun playlistDescription(context: Context, row: LibraryRow.Item): String = listOfNotNull(
            row.playlist.name,
            context.getString(R.string.playlist_kind).lowercase(),
            songs(context, row.playlist.songCount),
            owner(context, row),
            context.getString(R.string.playlist_downloaded_label).takeIf { row.downloaded },
            context.getString(R.string.playlist_pinned_label).takeIf { row.pinned },
        ).joinToString(", ")

        fun folderDescription(context: Context, row: LibraryRow.Folder): String = listOfNotNull(
            row.folder.name,
            context.getString(R.string.playlist_folder_label),
            playlists(context, row.playlistCount),
            context.getString(R.string.playlist_pinned_label).takeIf { row.folder.pinned },
        ).joinToString(", ")

        /** What tells two rows apart, and what they show; compared as strings for DiffUtil. */
        private fun key(row: LibraryRow): String = when (row) {
            is LibraryRow.Folder -> "f${row.folder.id}"
            is LibraryRow.Item -> "p${row.playlist.id}"
            is LibraryRow.Header -> "h${row.title}"
            else -> row.javaClass.simpleName
        }

        private fun content(row: LibraryRow): String = when (row) {
            is LibraryRow.Item -> with(row.playlist) {
                listOf(id, name, songCount, duration, coverArtId, owner, row.pinned, row.downloaded, row.mine).joinToString("|")
            }
            else -> row.toString()
        }

        private val DIFF = object : DiffUtil.ItemCallback<LibraryRow>() {
            override fun areItemsTheSame(oldItem: LibraryRow, newItem: LibraryRow) = key(oldItem) == key(newItem)
            override fun areContentsTheSame(oldItem: LibraryRow, newItem: LibraryRow) = content(oldItem) == content(newItem)
        }
    }
}
