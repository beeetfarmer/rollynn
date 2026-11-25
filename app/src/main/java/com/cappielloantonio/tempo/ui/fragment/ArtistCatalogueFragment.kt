package com.cappielloantonio.tempo.ui.fragment

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentArtistCatalogueBinding
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.ui.adapter.ArtistIndexAdapter
import com.cappielloantonio.tempo.util.ArtistIndex
import com.cappielloantonio.tempo.util.ArtistRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.ArtistCatalogueViewModel

/** Artists: A–Z under letter headings with a rail to jump, or a grid of round pictures. */
class ArtistCatalogueFragment : Fragment() {
    private var bind: FragmentArtistCatalogueBinding? = null
    private val model: ArtistCatalogueViewModel by activityViewModels()
    private lateinit var adapter: ArtistIndexAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.loadArtists()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentArtistCatalogueBinding.inflate(inflater, container, false)
        bind = b
        b.artistHeader.libraryTitle.setText(R.string.library_title_artist)
        LibraryPage.bindBackLink(this, b.artistHeader.libraryBack)
        b.artistFind.libraryFind.setHint(R.string.artist_find_hint)
        b.artistFind.libraryFind.doOnTextChanged { _, _, _, _ -> render() }
        adapter = ArtistIndexAdapter(
            onClick = { findNavController().navigate(R.id.artistPageFragment, bundleOf(Constants.ARTIST_OBJECT to it)) },
            onLongClick = { findNavController().navigate(R.id.artistBottomSheetDialog, bundleOf(Constants.ARTIST_OBJECT to it)) },
        )
        b.artistCatalogueRecyclerView.adapter = adapter
        b.artistViewList.setOnClickListener { setGrid(false) }
        b.artistViewGrid.setOnClickListener { setGrid(true) }
        applyLayout()
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model.artistList.observe(viewLifecycleOwner) { render() }
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }

    private val grid get() = !Preferences.isArtistCatalogueListMode()

    private fun setGrid(grid: Boolean) {
        Preferences.setArtistCatalogueListMode(!grid)
        applyLayout()
        render()
    }

    private fun applyLayout() {
        val b = bind ?: return
        val span = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) Preferences.getLandscapeItemsPerRow() + 1 else 3
        b.artistCatalogueRecyclerView.layoutManager = if (grid) GridLayoutManager(requireContext(), span) else LinearLayoutManager(requireContext())
        val pad = (if (grid) 14 else 0) * resources.displayMetrics.density
        b.artistCatalogueRecyclerView.setPadding(pad.toInt(), b.artistCatalogueRecyclerView.paddingTop, pad.toInt(), b.artistCatalogueRecyclerView.paddingBottom)
        adapter.grid = grid
        b.artistViewList.isSelected = !grid
        b.artistViewGrid.isSelected = grid
    }

    private fun render() {
        val b = bind ?: return
        val all: List<ArtistID3> = model.artistList.value.orEmpty()
        val query = b.artistFind.libraryFind.text.toString()
        val byAlbumCount = Preferences.getArtistSortOrder() == Constants.ARTIST_ORDER_BY_ALBUM_COUNT
        val rows = ArtistIndex.rows(all, query, !grid, byAlbumCount)
        adapter.submitList(rows)
        b.artistHeader.libraryCount.text = resources.getQuantityString(R.plurals.artist_count, all.size, all.size)
        b.artistNoMatch.isVisible = rows.isEmpty() && query.isNotBlank()
        val letters = rows.filterIsInstance<ArtistRow.Letter>().map { it.letter }
        // The rail only for the whole list: a filtered one is short enough to scroll.
        LibraryPage.bindRail(b.artistRail, if (query.isBlank()) letters else emptyList()) { letter ->
            val at = adapter.positionOf(letter)
            if (at >= 0) {
                b.artistAppBar.setExpanded(false)
                (b.artistCatalogueRecyclerView.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(at, 0)
            }
        }
        b.artistCatalogueRecyclerView.setPadding(
            b.artistCatalogueRecyclerView.paddingLeft, b.artistCatalogueRecyclerView.paddingTop,
            if (b.artistRail.isVisible) (18 * resources.displayMetrics.density).toInt() else b.artistCatalogueRecyclerView.paddingLeft,
            b.artistCatalogueRecyclerView.paddingBottom,
        )
    }
}
