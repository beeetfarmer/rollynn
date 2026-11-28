package com.cappielloantonio.tempo.ui.menu

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.popinn.PopinnArtist
import com.cappielloantonio.tempo.popinn.PopinnGlide
import com.cappielloantonio.tempo.popinn.PopinnRepository
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Picks an artist to narrow the music videos to. Only a screenful of artists is ever loaded:
 * the busiest ones to start with, then whatever the server finds for the typed name, so it
 * costs the same with ten artists or ten thousand. The pick goes back as a fragment result.
 */
class ArtistPickerSheet : BottomSheetDialogFragment() {
    private val handler = Handler(Looper.getMainLooper())
    private val repository = PopinnRepository()
    private val rows = Rows()
    private var query = ""

    /** Bumped per request, so an answer to an older search is dropped. */
    private var generation = 0
    private val search = Runnable { load() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.bottom_sheet_artist_picker, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        (dialog as? BottomSheetDialog)?.behavior?.apply { state = BottomSheetBehavior.STATE_EXPANDED; skipCollapsed = true }
        rows.selectedId = arguments?.getString(SELECTED)
        view.findViewById<RecyclerView>(R.id.artist_picker_list).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = rows
        }
        val find = view.findViewById<TextView>(R.id.library_find)
        find.setHint(R.string.music_video_find_artist)
        find.doAfterTextChanged { text ->
            val typed = text?.toString()?.trim().orEmpty()
            if (typed == query) return@doAfterTextChanged
            query = typed
            handler.removeCallbacks(search)
            handler.postDelayed(search, SEARCH_DELAY_MS)
        }
        load()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(search)
        super.onDestroyView()
    }

    private fun load() {
        val view = view ?: return
        val asked = ++generation
        view.findViewById<View>(R.id.artist_picker_progress).isVisible = rows.itemCount == 0
        val source = if (query.isEmpty()) repository.searchVideoArtists("", BROWSE_FETCH, BROWSE_SHOWN)
            else repository.searchVideoArtists(query, SEARCH_LIMIT, SEARCH_LIMIT)
        source.observe(viewLifecycleOwner) { artists -> if (asked == generation) show(artists.orEmpty()) }
    }

    private fun show(artists: List<PopinnArtist>) {
        val view = view ?: return
        view.findViewById<View>(R.id.artist_picker_progress).isVisible = false
        rows.artists = artists
        val message = view.findViewById<TextView>(R.id.artist_picker_message)
        message.isVisible = artists.isEmpty()
        message.setText(if (query.isEmpty()) R.string.music_video_no_artists else R.string.music_video_no_artist_match)
    }

    private fun pick(artist: PopinnArtist) {
        parentFragmentManager.setFragmentResult(REQUEST, bundleOf(ARTIST_ID to artist.id, ARTIST_NAME to artist.name))
        dismiss()
    }

    private inner class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var selectedId: String? = null
        var artists: List<PopinnArtist> = emptyList()
            set(value) { field = value; notifyDataSetChanged() }

        override fun getItemCount() = artists.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_artist_picker_row, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val artist = artists[position]
            val row = holder.itemView
            val name = artist.name.orEmpty()
            val count = row.resources.getQuantityString(R.plurals.music_video_count, artist.videoCount, artist.videoCount)
            row.findViewById<TextView>(R.id.artist_picker_name).text = name
            row.findViewById<TextView>(R.id.artist_picker_count).text = count
            row.findViewById<View>(R.id.artist_picker_check).isVisible = artist.id == selectedId
            row.contentDescription = "$name, $count"
            Glide.with(row).load(PopinnGlide.toGlideUrl(artist.imageUrl))
                .placeholder(R.drawable.ic_placeholder_artist).error(R.drawable.ic_placeholder_artist)
                .into(row.findViewById<ImageView>(R.id.artist_picker_image))
            row.setOnClickListener { pick(artist) }
        }
    }

    companion object {
        const val REQUEST = "music_video_artist"
        const val ARTIST_ID = "artist_id"
        const val ARTIST_NAME = "artist_name"
        private const val SELECTED = "selected"

        /** Artists shown before anything is typed, from one page of [BROWSE_FETCH]. */
        const val BROWSE_SHOWN = 20
        const val BROWSE_FETCH = 200
        const val SEARCH_LIMIT = 30
        const val SEARCH_DELAY_MS = 350L

        @JvmStatic
        fun show(host: androidx.fragment.app.Fragment, selectedId: String?) {
            ArtistPickerSheet().apply { arguments = bundleOf(SELECTED to selectedId) }.show(host.childFragmentManager, REQUEST)
        }
    }
}
