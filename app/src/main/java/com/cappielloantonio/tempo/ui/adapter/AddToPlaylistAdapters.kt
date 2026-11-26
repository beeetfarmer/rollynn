package com.cappielloantonio.tempo.ui.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ItemAddPlaylistRowBinding
import com.cappielloantonio.tempo.databinding.ItemAddRecentBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.AddRow
import com.cappielloantonio.tempo.util.Containment
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.R as MaterialR

private object AddRowDiff : DiffUtil.ItemCallback<AddRow>() {
    override fun areItemsTheSame(a: AddRow, b: AddRow) = a.key == b.key
    override fun areContentsTheSame(a: AddRow, b: AddRow) = a == b
}

/** What a playlist row says under its name: its size, "New · empty", or how much it holds already. */
fun addRowSubtitle(context: Context, row: AddRow.Item): String = when (val c = row.containment) {
    Containment.All -> context.getString(R.string.add_to_playlist_already)
    is Containment.Some -> context.getString(R.string.add_to_playlist_contains, c.count, c.of)
    else -> if (row.target.isNew) context.getString(R.string.add_to_playlist_new_empty)
    else PlaylistLibraryAdapter.songs(context, row.target.songCount)
}

/** "Highway Anthems, 36 songs, selected" / "Late Night Drive, already added, unavailable". */
fun addRowDescription(context: Context, row: AddRow.Item): String = listOfNotNull(
    row.target.name,
    addRowSubtitle(context, row),
    when {
        !row.enabled -> context.getString(R.string.add_to_playlist_unavailable)
        row.selected -> context.getString(R.string.add_to_playlist_selected)
        else -> null
    },
).joinToString(", ")

class AddToPlaylistAdapter(
    private val onItem: (AddRow.Item) -> Unit,
    private val onFolder: (AddRow.Folder) -> Unit,
) : ListAdapter<AddRow, AddToPlaylistAdapter.Holder>(AddRowDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemAddPlaylistRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val b: ItemAddPlaylistRowBinding) : RecyclerView.ViewHolder(b.root) {
        private val context get() = b.root.context
        private val density get() = context.resources.displayMetrics.density

        fun bind(row: AddRow) {
            val depth = when (row) { is AddRow.Folder -> row.depth; is AddRow.Item -> row.depth }
            b.root.updatePaddingRelative(start = ((20 + 20 * depth) * density).toInt())
            when (row) {
                is AddRow.Folder -> bindFolder(row)
                is AddRow.Item -> bindItem(row)
            }
        }

        private fun bindFolder(row: AddRow.Folder) {
            b.addRowCover.isVisible = false
            b.addRowFolderArt.isVisible = true
            b.addRowFolderArt.setCovers(row.covers)
            b.addRowFolderIcon.isVisible = true
            b.addRowName.text = row.folder.name
            b.addRowSubtitle.text = context.getString(R.string.playlist_folder_kind, PlaylistLibraryAdapter.playlists(context, row.playlistCount))
            b.addRowSubtitle.setTextColor(UIUtil.getThemeColor(context, MaterialR.attr.colorOnSurfaceVariant))
            b.addRowCheck.isVisible = false
            b.addRowChevron.isVisible = true
            b.addRowChevron.animate().rotation(if (row.expanded) 90f else 0f).setDuration(200).start()
            b.root.alpha = 1f
            b.root.isSelected = false
            b.root.isEnabled = true
            b.root.setOnClickListener { onFolder(row) }
            b.root.contentDescription = listOf(row.folder.name, b.addRowSubtitle.text).joinToString(", ")
            ViewCompat.setStateDescription(b.root, context.getString(if (row.expanded) R.string.add_to_playlist_expanded else R.string.add_to_playlist_collapsed))
            ViewCompat.replaceAccessibilityAction(b.root, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                context.getString(if (row.expanded) R.string.add_to_playlist_collapse else R.string.add_to_playlist_expand), null)
        }

        private fun bindItem(row: AddRow.Item) {
            b.addRowCover.isVisible = true
            b.addRowFolderArt.isVisible = false
            CustomGlideRequest.Builder.from(context, row.target.coverArtId, CustomGlideRequest.ResourceType.Playlist).build().into(b.addRowCover)
            b.addRowFolderIcon.isVisible = false
            b.addRowName.text = row.target.name
            b.addRowSubtitle.text = addRowSubtitle(context, row)
            b.addRowSubtitle.setTextColor(UIUtil.getThemeColor(context,
                if (row.containment == Containment.All || row.containment is Containment.Some) MaterialR.attr.colorPrimary else MaterialR.attr.colorOnSurfaceVariant))
            b.addRowChevron.isVisible = false
            bindCheck(b.addRowCheck, b.addRowTick, row.checked, R.drawable.bg_add_check_off)
            b.root.alpha = if (row.enabled) 1f else 0.6f
            b.root.isSelected = row.selected
            b.root.isEnabled = row.enabled
            b.root.setOnClickListener { onItem(row) }
            b.root.contentDescription = addRowDescription(context, row)
            ViewCompat.setStateDescription(b.root, "")
        }
    }
}

class AddRecentAdapter(private val onItem: (AddRow.Item) -> Unit) :
    ListAdapter<AddRow, AddRecentAdapter.Holder>(AddRowDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemAddRecentBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position) as AddRow.Item)

    inner class Holder(private val b: ItemAddRecentBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(row: AddRow.Item) {
            val context = b.root.context
            CustomGlideRequest.Builder.from(context, row.target.coverArtId, CustomGlideRequest.ResourceType.Playlist).build().into(b.addRecentCover)
            b.addRecentName.text = row.target.name
            b.addRecentRing.isVisible = row.selected
            bindCheck(b.addRecentCheck, b.addRecentTick, row.checked, R.drawable.bg_add_check_cover_off)
            b.root.alpha = if (row.enabled) 1f else 0.6f
            b.root.isEnabled = row.enabled
            b.root.setOnClickListener { onItem(row) }
            b.root.contentDescription = addRowDescription(context, row)
        }
    }
}

private fun bindCheck(circle: View, tick: View, checked: Boolean, offBackground: Int) {
    circle.setBackgroundResource(if (checked) R.drawable.bg_add_check_on else offBackground)
    tick.isVisible = checked
}
