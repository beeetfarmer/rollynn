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
import androidx.recyclerview.widget.GridLayoutManager
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentSeeAllBinding
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.ui.adapter.GenreTileAdapter
import com.cappielloantonio.tempo.ui.adapter.GridGap
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.GenreCatalogueViewModel

/**
 * Every genre as Search's coloured tiles, two to a row, under the shared header: back link,
 * title and count, find, and Name / Most songs / Random pills, with a link to mix genres.
 */
class GenreCatalogueFragment : Fragment() {
    private var bind: FragmentSeeAllBinding? = null
    private val model: GenreCatalogueViewModel by activityViewModels()
    private lateinit var tiles: GenreTileAdapter
    private var all: List<Genre>? = null
    private var query = ""
    private var sort = GenreSort.NAME
    private val seed = System.nanoTime()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentSeeAllBinding.inflate(inflater, container, false)
        bind = b
        tiles = GenreTileAdapter { genre ->
            findNavController().navigate(R.id.songListPageFragment,
                bundleOf(Constants.MEDIA_BY_GENRE to Constants.MEDIA_BY_GENRE, Constants.GENRE_OBJECT to genre))
        }
        val gap = (12 * resources.displayMetrics.density).toInt()
        b.seeAllList.layoutManager = GridLayoutManager(requireContext(), 2)
        b.seeAllList.addItemDecoration(GridGap(gap))
        b.seeAllList.setPadding((20 * resources.displayMetrics.density).toInt(), b.seeAllList.paddingTop,
            (20 * resources.displayMetrics.density).toInt(), b.seeAllList.paddingBottom)
        b.seeAllList.adapter = tiles
        SeeAll.bind(this, b.seeAllHeader, getString(R.string.library_title_genre), GenreSort.values().map { getString(it.label) }, sort.ordinal,
            onSort = { sort = GenreSort.values()[it]; show() },
            onQuery = { query = it; show() })
        b.seeAllHeader.seeAllLink.isVisible = true
        b.seeAllHeader.seeAllLink.setText(R.string.genre_mix)
        b.seeAllHeader.seeAllLink.setOnClickListener { findNavController().navigate(R.id.action_genreCatalogueFragment_to_filterFragment) }
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model.genreList.observe(viewLifecycleOwner) { list ->
            all = list.orEmpty()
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
        SeeAll.count(b.seeAllHeader, resources.getQuantityString(R.plurals.genre_count, list.size, list.size))
        tiles.genres = sorted(list, query, sort, seed)
        b.seeAllMessage.isVisible = tiles.itemCount == 0
        b.seeAllMessage.setText(if (list.isEmpty()) R.string.see_all_empty else R.string.genre_no_match)
    }

    enum class GenreSort(val label: Int) { NAME(R.string.menu_sort_name), SONGS(R.string.genre_sort_most_songs), RANDOM(R.string.menu_sort_random) }

    companion object {
        /** The genres matching [query] in [sort] order; [seed] keeps Random the same while the page is open. */
        @JvmStatic
        fun sorted(genres: List<Genre>, query: String, sort: GenreSort, seed: Long): List<Genre> {
            val shown = genres.filter { !it.genre.isNullOrBlank() && SeeAll.matches(query, it.genre) }
            return when (sort) {
                GenreSort.NAME -> shown.sortedBy { com.cappielloantonio.tempo.util.LikedSongs.normalize(it.genre) }
                GenreSort.SONGS -> shown.sortedWith(compareByDescending<Genre> { it.songCount }.thenBy { it.genre?.lowercase() })
                GenreSort.RANDOM -> shown.shuffled(kotlin.random.Random(seed))
            }
        }
    }
}
