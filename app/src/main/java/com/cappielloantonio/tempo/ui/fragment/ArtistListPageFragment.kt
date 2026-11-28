package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.ui.adapter.ArtistIndexAdapter
import com.cappielloantonio.tempo.util.ArtistRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LikedSongs
import com.cappielloantonio.tempo.viewmodel.ArtistListPageViewModel

/**
 * A See all list of artists (Top played, Recently played, Starred), in the Artists page's style:
 * back link, big title and count, find, sort pills, then round pictures with album counts.
 */
class ArtistListPageFragment : Fragment() {
    private var bind: FragmentSeeAllBinding? = null
    private val model: ArtistListPageViewModel by activityViewModels()
    private lateinit var artists: ArtistIndexAdapter
    private var all: List<ArtistID3>? = null
    private var query = ""
    private var byName = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSeeAllBinding.inflate(inflater, container, false)
        bind = b
        val title = readArguments()
        artists = ArtistIndexAdapter(
            onClick = { findNavController().navigate(R.id.artistPageFragment, bundleOf(Constants.ARTIST_OBJECT to it)) },
            onLongClick = { findNavController().navigate(R.id.artistBottomSheetDialog, bundleOf(Constants.ARTIST_OBJECT to it)) },
        )
        b.seeAllList.adapter = artists
        SeeAll.bind(this, b.seeAllHeader, title, listOf(getString(R.string.menu_sort_default), getString(R.string.menu_sort_name)), 0,
            onSort = { byName = it == 1; show() },
            onQuery = { query = it; show() })
        SeeAll.bindLayout(b.seeAllHeader, "artists", defaultList = true) { list ->
            artists.grid = !list
            SeeAll.applyLayout(b.seeAllList, list, 3)
        }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model.getArtistList(viewLifecycleOwner).observe(viewLifecycleOwner) { list ->
            all = list
            show()
        }
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }

    private fun show() {
        val b = bind ?: return
        val list = all ?: return
        SeeAll.count(b.seeAllHeader, resources.getQuantityString(R.plurals.artist_count, list.size, list.size))
        val rows = rows(list, query, byName)
        artists.submitList(rows)
        b.seeAllMessage.isVisible = rows.isEmpty()
        b.seeAllMessage.setText(if (list.isEmpty()) R.string.see_all_empty else R.string.artist_no_match)
    }

    /** Which artists this page shows, from the arguments it was opened with; returns its title. */
    private fun readArguments(): String {
        val args = requireArguments()
        fun has(key: String) = args.getString(key) != null
        val (title, label) = when {
            has(Constants.ARTIST_STARRED) -> Constants.ARTIST_STARRED to R.string.artist_list_page_starred
            has(Constants.ARTIST_DOWNLOADED) -> Constants.ARTIST_DOWNLOADED to R.string.artist_list_page_downloaded
            has(Constants.ARTIST_RECENTLY_PLAYED) -> Constants.ARTIST_RECENTLY_PLAYED to R.string.artist_list_page_recently_played
            else -> Constants.ARTIST_TOP_PLAYED to R.string.artist_list_page_top_played
        }
        model.title = title
        return getString(label)
    }

    companion object {
        /** [artists] matching [query]: in the list's own order, or A–Z ("The" ignored) when [byName]. */
        @JvmStatic
        fun rows(artists: List<ArtistID3>, query: String, byName: Boolean): List<ArtistRow> {
            val shown = artists.filter { SeeAll.matches(query, it.name) }
            val ordered = if (byName) shown.sortedBy { LikedSongs.normalize(it.name.orEmpty().removePrefix("The ").removePrefix("the ")) } else shown
            return ordered.map { ArtistRow.Artist(it) }
        }
    }
}
