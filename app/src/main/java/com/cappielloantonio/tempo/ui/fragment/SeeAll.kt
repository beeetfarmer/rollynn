package com.cappielloantonio.tempo.ui.fragment

import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ViewSeeAllHeaderBinding
import com.cappielloantonio.tempo.util.LikedSongs

/**
 * What the See all pages share (the songs, albums and artists opened from a Home section or
 * Library), in the same style as Albums and Liked Songs: a back link naming where it goes, the
 * page's big title and count, the find field and sort pills.
 */
object SeeAll {
    /** Sets up [header] for a page called [title]; [onQuery] gets the find text, [onSort] a pill's index. */
    fun bind(
        fragment: Fragment,
        header: ViewSeeAllHeaderBinding,
        title: String,
        sorts: List<String>,
        selected: Int,
        onSort: (Int) -> Unit,
        onQuery: (String) -> Unit,
    ) {
        val back = header.seeAllTitle.libraryBack
        back.isVisible = true
        back.text = ImmersivePage.backLabel(fragment)
        back.contentDescription = fragment.getString(R.string.playlist_back_to, back.text)
        back.setOnClickListener { fragment.findNavController().popBackStack() }
        header.seeAllTitle.libraryTitle.text = title
        header.seeAllFind.libraryFind.hint = fragment.getString(R.string.see_all_find_hint, title)
        header.seeAllFind.libraryFind.doAfterTextChanged { onQuery(it?.toString().orEmpty()) }
        LibraryPage.bindPills(header.seeAllSorts, sorts, selected, onSort)
        (header.seeAllSorts.parent as android.view.View).isVisible = sorts.size > 1
    }

    fun count(header: ViewSeeAllHeaderBinding, text: CharSequence) {
        header.seeAllTitle.libraryCount.text = text
    }

    /** Whether any of [fields] holds [query], ignoring case and accents; an empty query matches all. */
    @JvmStatic
    fun matches(query: String, vararg fields: String?): Boolean {
        val q = LikedSongs.normalize(query.trim())
        return q.isEmpty() || fields.any { LikedSongs.normalize(it).contains(q) }
    }
}
