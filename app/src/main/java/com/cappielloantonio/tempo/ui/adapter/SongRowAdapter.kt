package com.cappielloantonio.tempo.ui.adapter

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ItemSongRowBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.R as MaterialR

/** One row of a playlist's songs, Liked Songs or the recommendations under a playlist. */
sealed interface SongRow {
    /** [index] is the song's place in the full, unsorted list (what the server's playlist calls it). */
    data class Track(
        val song: Child,
        val index: Int,
        val subtitle: String,
        val downloaded: Boolean,
        val liked: Boolean = false,
        /** Set where rows move about (editing), so a moved row stays the same row. */
        val key: String? = null,
        /** Small text at the end of the row, such as a downloaded song's size. */
        val detail: String? = null,
    ) : SongRow

    /** [letter]: an A–Z heading in the accent colour, rather than a quiet group label. */
    data class Header(val label: String, val letter: Boolean = false) : SongRow
    data class Section(val title: Int, val subtitle: Int) : SongRow
    data class Recommendation(val song: Child, val added: Boolean) : SongRow
    data class Message(val title: Int, val hint: Int) : SongRow
}

class SongRowAdapter(private val listener: Listener) : ListAdapter<SongRow, RecyclerView.ViewHolder>(DIFF) {

    interface Listener {
        fun onTrack(row: SongRow.Track)
        fun onTrackMore(row: SongRow.Track, anchor: View)
        /** A long-press: the quick menu where there is one, the full menu otherwise. */
        fun onTrackLongPress(row: SongRow.Track, anchor: View) = onTrackMore(row, anchor)
        fun onHeart(row: SongRow.Track) {}
        fun onRecommendation(row: SongRow.Recommendation) {}
        fun onAdd(row: SongRow.Recommendation) {}
        fun onRemove(row: SongRow.Track) {}
        fun onStartDrag(holder: RecyclerView.ViewHolder) {}
    }

    /** Liked Songs shows a heart on each row to unlike it. */
    var hearts = false

    /** Editing a playlist: rows get a remove button and a drag handle instead of their menu. */
    var editing = false

    private var progress: Map<String, Float> = emptyMap()

    /** Songs downloading right now, 0–1, each showing a small ring until it's done. */
    fun setDownloadProgress(map: Map<String, Float>) {
        val old = progress
        progress = map
        currentList.forEachIndexed { i, row ->
            val id = (row as? SongRow.Track)?.song?.id ?: return@forEachIndexed
            if (old[id] != map[id]) notifyItemChanged(i, DOWNLOAD)
        }
    }

    /** Redraws [songId]'s rows after its like or rating changed elsewhere. */
    fun songChanged(songId: String) {
        currentList.forEachIndexed { i, row ->
            if ((row as? SongRow.Track)?.song?.id == songId) notifyItemChanged(i)
        }
    }

    private var nowPlayingId: String? = null
    private var playing = false

    /** Highlights the row of the song the player is on. */
    fun setNowPlaying(id: String?, isPlaying: Boolean) {
        if (id == nowPlayingId && isPlaying == playing) return
        val old = nowPlayingId
        nowPlayingId = id
        playing = isPlaying
        currentList.forEachIndexed { i, row ->
            val songId = (row as? SongRow.Track)?.song?.id
            if (songId != null && (songId == old || songId == id)) notifyItemChanged(i, PLAYBACK)
        }
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is SongRow.Track, is SongRow.Recommendation -> SONG
        is SongRow.Header -> if ((getItem(position) as SongRow.Header).letter) LETTER else HEADER
        is SongRow.Section -> SECTION
        is SongRow.Message -> MESSAGE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            SONG -> SongHolder(ItemSongRowBinding.inflate(inflater, parent, false))
            HEADER -> Plain(inflater.inflate(R.layout.item_playlist_header, parent, false))
            LETTER -> Plain(inflater.inflate(R.layout.item_library_letter, parent, false))
            SECTION -> Plain(inflater.inflate(R.layout.item_song_section, parent, false))
            else -> Plain(inflater.inflate(R.layout.item_playlist_empty, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        when {
            holder !is SongHolder || payloads.isEmpty() -> onBindViewHolder(holder, position)
            else -> {
                if (PLAYBACK in payloads) holder.bindPlayback(getItem(position))
                if (DOWNLOAD in payloads) (getItem(position) as? SongRow.Track)?.let(holder::bindDownload)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is SongRow.Track -> (holder as SongHolder).bind(row)
            is SongRow.Recommendation -> (holder as SongHolder).bind(row)
            is SongRow.Header -> (holder.itemView as TextView).text = row.label
            is SongRow.Section -> {
                holder.itemView.findViewById<TextView>(R.id.section_title).setText(row.title)
                holder.itemView.findViewById<TextView>(R.id.section_subtitle).setText(row.subtitle)
            }
            is SongRow.Message -> {
                (holder.itemView as ViewGroup).getChildAt(0).let { (it as TextView).setText(row.title) }
                holder.itemView.findViewById<TextView>(R.id.empty_hint).setText(row.hint)
            }
        }
    }

    private class Plain(view: View) : RecyclerView.ViewHolder(view)

    inner class SongHolder(private val b: ItemSongRowBinding) : RecyclerView.ViewHolder(b.root) {
        private val context = b.root.context
        private val title = UIUtil.getThemeColor(context, MaterialR.attr.colorOnSurface)
        private val accent = UIUtil.getThemeColor(context, MaterialR.attr.colorPrimary)
        private val highlight = GradientDrawable().apply {
            setColor(ColorUtils.setAlphaComponent(title, 18))
            cornerRadius = 12 * context.resources.displayMetrics.density
        }
        private val ripple = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            .run { getResourceId(0, 0).also { recycle() } }

        private fun bindSong(song: Child, subtitle: String, downloaded: Boolean) {
            CustomGlideRequest.Builder.from(context, song.coverArtId, CustomGlideRequest.ResourceType.Song).build().into(b.songCover)
            b.songTitle.text = song.title
            b.songExplicit.isVisible = song.isExplicit
            b.songSubtitle.text = subtitle
            b.songDownloaded.isVisible = downloaded
            b.songDownloadProgress.isVisible = false
        }

        /** The small heart and stars; Liked Songs has its own big heart instead. */
        private fun bindMarks(song: Child) {
            val liked = song.starred != null && !hearts
            val rating = song.userRating ?: 0
            b.songLiked.isVisible = liked
            b.songRating.isVisible = rating > 0
            b.songRating.text = "★".repeat(rating) + "☆".repeat((5 - rating).coerceAtLeast(0))
            b.songMarks.isVisible = (liked || rating > 0) && !editing
        }

        private fun bindDetail(detail: String?) {
            b.songDetail.isVisible = detail != null && !editing
            b.songDetail.text = detail
        }

        fun bindDownload(row: SongRow.Track) {
            val p = progress[row.song.id]
            val busy = p != null && p < 1f
            b.songDownloadProgress.isVisible = busy
            if (busy) b.songDownloadProgress.setProgressCompat((p!! * 100).toInt(), false)
            b.songDownloaded.isVisible = row.downloaded && !busy
        }

        fun bind(row: SongRow.Track) {
            bindSong(row.song, row.subtitle, row.downloaded)
            b.songAdd.isVisible = false
            bindMarks(row.song)
            bindDetail(row.detail)
            bindDownload(row)
            b.songRemove.isVisible = editing
            b.songRemove.contentDescription = context.getString(R.string.playlist_remove_song, row.song.title)
            b.songRemove.setOnClickListener { listener.onRemove(row) }
            b.songDrag.isVisible = editing
            b.songDrag.contentDescription = context.getString(R.string.playlist_reorder_song, row.song.title)
            b.songDrag.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> listener.onStartDrag(this)
                    android.view.MotionEvent.ACTION_UP -> v.performClick()
                }
                false
            }
            b.songHeart.isVisible = hearts && !editing
            b.songHeart.contentDescription = context.getString(R.string.liked_remove_description, row.song.title)
            b.songHeart.setOnClickListener { listener.onHeart(row) }
            b.songMore.isVisible = !editing
            b.songMore.contentDescription = context.getString(R.string.playlist_more_options, row.song.title)
            b.songMore.setOnClickListener { listener.onTrackMore(row, it) }
            if (editing) {
                b.root.setOnClickListener(null)
                b.root.setOnLongClickListener(null)
                b.root.isClickable = false
            } else {
                b.root.setOnClickListener { listener.onTrack(row) }
                b.root.setOnLongClickListener { listener.onTrackLongPress(row, b.songMore); true }
            }
            bindPlayback(row)
        }

        fun bind(row: SongRow.Recommendation) {
            bindSong(row.song, row.song.artist.orEmpty(), false)
            b.songMarks.isVisible = false
            bindDetail(null)
            b.songRemove.isVisible = false
            b.songDrag.isVisible = false
            b.songHeart.isVisible = false
            b.songMore.isVisible = false
            b.songAdd.isVisible = true
            b.songAdd.isSelected = row.added
            b.songAddIcon.setImageResource(if (row.added) R.drawable.ic_check else R.drawable.ic_add)
            b.songAddIcon.setColorFilter(if (row.added) UIUtil.getThemeColor(context, MaterialR.attr.colorOnPrimary) else accent)
            b.songAdd.contentDescription = context.getString(
                if (row.added) R.string.playlist_recommendation_added else R.string.playlist_recommendation_add, row.song.title)
            androidx.core.view.ViewCompat.setStateDescription(b.songAdd,
                context.getString(if (row.added) R.string.playlist_recommendation_state_added else R.string.playlist_recommendation_state_not_added))
            b.songAdd.setOnClickListener { listener.onAdd(row) }
            b.root.setOnClickListener { listener.onRecommendation(row) }
            b.root.setOnLongClickListener(null)
            bindPlayback(row)
        }

        fun bindPlayback(row: SongRow) {
            val song = when (row) {
                is SongRow.Track -> row.song
                is SongRow.Recommendation -> row.song
                else -> return
            }
            val current = song.id == nowPlayingId && !editing
            if (current) b.root.background = highlight else b.root.setBackgroundResource(ripple)
            b.songTitle.setTextColor(if (current) accent else title)
            b.songCoverDim.isVisible = current
            b.songEqualizer.isVisible = current
            b.songEqualizer.playing = current && playing
            b.root.contentDescription = listOfNotNull(
                song.title,
                (row as? SongRow.Track)?.subtitle ?: song.artist,
                context.getString(R.string.song_now_playing).takeIf { current },
                context.getString(R.string.song_explicit_label).takeIf { song.isExplicit },
                context.getString(R.string.playlist_downloaded_label).takeIf { (row as? SongRow.Track)?.downloaded == true },
                context.getString(R.string.song_liked_label).takeIf { song.starred != null && !hearts },
                song.userRating?.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.song_rating_label, it, it) },
            ).joinToString(", ")
        }
    }

    companion object {
        private const val SONG = 0
        private const val HEADER = 1
        private const val SECTION = 2
        private const val MESSAGE = 3
        private const val LETTER = 4
        private val PLAYBACK = Any()
        private val DOWNLOAD = Any()

        private fun key(row: SongRow): String = when (row) {
            is SongRow.Track -> row.key ?: "t${row.index}:${row.song.id}"
            is SongRow.Recommendation -> "r${row.song.id}"
            is SongRow.Header -> "h${row.label}"
            is SongRow.Section -> "s${row.title}"
            is SongRow.Message -> "m${row.title}"
        }

        private fun content(row: SongRow): String = when (row) {
            is SongRow.Track -> listOf(row.song.title, row.song.coverArtId, row.subtitle, row.downloaded, row.liked, row.song.isExplicit, row.detail).joinToString("|")
            is SongRow.Recommendation -> "${row.song.title}|${row.added}"
            else -> row.toString()
        }

        private val DIFF = object : DiffUtil.ItemCallback<SongRow>() {
            override fun areItemsTheSame(oldItem: SongRow, newItem: SongRow) = key(oldItem) == key(newItem)
            override fun areContentsTheSame(oldItem: SongRow, newItem: SongRow) = content(oldItem) == content(newItem)
        }
    }
}
