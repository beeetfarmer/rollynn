package com.cappielloantonio.tempo.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.util.ArtistRow

/** The Artists page: letter headings and rows in the list layout, round tiles in the grid. */
class ArtistIndexAdapter(
    private val onClick: (ArtistID3) -> Unit,
    private val onLongClick: (ArtistID3) -> Unit,
) : ListAdapter<ArtistRow, RecyclerView.ViewHolder>(DIFF) {
    var grid = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    override fun getItemViewType(position: Int) = when {
        getItem(position) is ArtistRow.Letter -> R.layout.item_library_letter
        grid -> R.layout.item_artist_tile
        else -> R.layout.item_artist_row
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(viewType, parent, false)) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val view = holder.itemView
        when (val row = getItem(position)) {
            is ArtistRow.Letter -> (view as TextView).text = row.letter
            is ArtistRow.Artist -> {
                val artist = row.artist
                view.findViewById<TextView>(R.id.artist_name).text = artist.name
                val albums = view.resources.getQuantityString(R.plurals.artist_album_count, artist.albumCount, artist.albumCount)
                view.findViewById<TextView>(R.id.artist_sub)?.text = albums
                view.contentDescription = if (grid) artist.name else "${artist.name}, $albums"
                CustomGlideRequest.Builder.from(view.context, artist.coverArtId, CustomGlideRequest.ResourceType.Artist)
                    .build().into(view.findViewById<ImageView>(R.id.artist_image))
                view.setOnClickListener { onClick(artist) }
                view.setOnLongClickListener { onLongClick(artist); true }
            }
        }
    }

    /** Where [letter]'s heading sits, or -1. */
    fun positionOf(letter: String) = currentList.indexOfFirst { it is ArtistRow.Letter && it.letter == letter }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<ArtistRow>() {
            override fun areItemsTheSame(a: ArtistRow, b: ArtistRow) = when {
                a is ArtistRow.Letter && b is ArtistRow.Letter -> a.letter == b.letter
                a is ArtistRow.Artist && b is ArtistRow.Artist -> a.artist.id == b.artist.id
                else -> false
            }

            override fun areContentsTheSame(a: ArtistRow, b: ArtistRow) = when {
                a is ArtistRow.Artist && b is ArtistRow.Artist ->
                    a.artist.name == b.artist.name && a.artist.albumCount == b.artist.albumCount && a.artist.coverArtId == b.artist.coverArtId
                else -> a == b
            }
        }
    }
}
