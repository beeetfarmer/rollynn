package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.FragmentFilterBinding
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.FilterViewModel
import com.google.android.material.chip.Chip

/**
 * Mix genres: every genre as a pill, any number picked, and a button at the bottom that opens
 * the songs of all of them once two or more are picked.
 */
class FilterFragment : Fragment() {
    private var bind: FragmentFilterBinding? = null
    private val model: FilterViewModel by activityViewModels()
    private var genres = emptyList<Genre>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentFilterBinding.inflate(inflater, container, false)
        bind = b
        ImmersivePage.padBelowStatusBar(b.root)
        SeeAll.title(this, b.filterHeader, getString(R.string.genre_mix))
        b.filterFind.libraryFind.setHint(R.string.genre_find_hint)
        b.filterFind.libraryFind.doAfterTextChanged { showChips() }
        b.finishFilteringTextViewClickable.setOnClickListener {
            if (model.filters.size < 2) return@setOnClickListener
            findNavController().navigate(R.id.action_filterFragment_to_songListPageFragment, bundleOf(
                Constants.MEDIA_BY_GENRES to Constants.MEDIA_BY_GENRES,
                "filters_list" to ArrayList(model.filters),
                "filter_name_list" to ArrayList(model.filterNames),
            ))
        }
        updateButton()
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model.genreList.observe(viewLifecycleOwner) { list ->
            genres = list.orEmpty().filter { !it.genre.isNullOrBlank() }
            bind?.loadingProgressBar?.isVisible = false
            showChips()
        }
    }

    override fun onDestroyView() {
        bind = null
        super.onDestroyView()
    }

    /** The genres matching the find text, the picked ones ticked. */
    private fun showChips() {
        val b = bind ?: return
        val query = b.filterFind.libraryFind.text?.toString().orEmpty()
        b.filtersChipsGroup.removeAllViews()
        for (genre in genres.filter { SeeAll.matches(query, it.genre) }) {
            val name = genre.genre!!
            val chip = layoutInflater.inflate(R.layout.item_sort_pill, b.filtersChipsGroup, false) as Chip
            chip.id = View.generateViewId()
            chip.text = name
            chip.isChecked = name in model.filters
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) model.addFilter(name, name) else model.removeFilter(name, name)
                updateButton()
            }
            b.filtersChipsGroup.addView(chip)
        }
        b.filterHeader.libraryCount.text = resources.getQuantityString(R.plurals.genre_count, genres.size, genres.size)
    }

    /** "Pick two or more" until there are two, then how many are in the mix. */
    private fun updateButton() {
        val b = bind ?: return
        val picked = model.filters.size
        b.finishFilteringTextViewClickable.isEnabled = picked >= 2
        b.finishFilteringTextViewClickable.text = if (picked >= 2) resources.getQuantityString(R.plurals.genre_mix_play, picked, picked)
            else getString(R.string.genre_mix_pick)
    }
}
