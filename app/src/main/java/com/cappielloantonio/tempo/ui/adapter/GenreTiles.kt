package com.cappielloantonio.tempo.ui.adapter

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.google.android.material.imageview.ShapeableImageView

/** Browse categories: the server's genres as coloured tiles, each with a tilted cover. */
class GenreTileAdapter(private val onClick: (Genre) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var genres: List<Genre> = emptyList()
        set(value) { field = value; notifyDataSetChanged() }
    var art: Map<String, String> = emptyMap()
        set(value) { field = value; notifyItemRangeChanged(0, itemCount) }

    override fun getItemCount() = genres.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_search_category, parent, false)) {}

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val genre = genres[position]
        val view = holder.itemView
        val radius = 14 * view.resources.displayMetrics.density
        view.background = GradientDrawable().apply {
            cornerRadius = radius
            setColor(CATEGORY_COLOURS[position % CATEGORY_COLOURS.size])
        }
        view.clipToOutline = true
        view.findViewById<TextView>(R.id.search_category_name).text = genre.genre
        val cover = view.findViewById<ShapeableImageView>(R.id.search_category_art)
        val coverId = art[genre.genre]
        cover.visibility = if (coverId == null) View.INVISIBLE else View.VISIBLE
        if (coverId != null) {
            CustomGlideRequest.Builder.from(view.context, coverId, CustomGlideRequest.ResourceType.Album).build().into(cover)
        }
        view.contentDescription = genre.genre
        view.setOnClickListener { onClick(genre) }
    }
}

/** Even gaps between the tiles of a two-column grid. */
class GridGap(private val gap: Int) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        val left = position % 2 == 0
        outRect.set(if (left) 0 else gap / 2, if (position >= 2) gap else 0, if (left) gap / 2 else 0, 0)
    }
}

/** Tile colours from the design, used in turn. */
private val CATEGORY_COLOURS = intArrayOf(
    Color.parseColor("#D6336C"), Color.parseColor("#E8590C"), Color.parseColor("#5F3DC4"),
    Color.parseColor("#2B8A3E"), Color.parseColor("#1971C2"), Color.parseColor("#C2255C"),
    Color.parseColor("#B35A00"), Color.parseColor("#0B7285"),
)
