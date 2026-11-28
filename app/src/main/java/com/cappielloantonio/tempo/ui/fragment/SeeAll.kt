package com.cappielloantonio.tempo.ui.fragment

import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ViewSeeAllHeaderBinding
import com.cappielloantonio.tempo.util.LikedSongs
import com.cappielloantonio.tempo.util.Preferences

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
        title(fragment, header.seeAllTitle, title)
        header.seeAllFind.libraryFind.hint = fragment.getString(R.string.see_all_find_hint, title)
        header.seeAllFind.libraryFind.doAfterTextChanged { onQuery(it?.toString().orEmpty()) }
        LibraryPage.bindPills(header.seeAllSorts, sorts, selected, onSort)
        (header.seeAllSorts.parent as android.view.View).isVisible = sorts.size > 1
    }

    /** The back link to where the page came from and the big [title], sized to fit. */
    @JvmStatic
    fun title(fragment: Fragment, header: com.cappielloantonio.tempo.databinding.ViewLibraryHeaderBinding, title: String) {
        val back = header.libraryBack
        back.isVisible = true
        back.text = ImmersivePage.backLabel(fragment)
        back.contentDescription = fragment.getString(R.string.playlist_back_to, back.text)
        back.setOnClickListener { fragment.findNavController().popBackStack() }
        header.libraryTitle.text = title
        header.libraryTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, titleSize(title))
    }

    /**
     * Shows the rows/grid switch, starting on [list]; [onChange] gets each switch. A page called
     * [kind] remembers its choice.
     */
    fun bindLayout(header: ViewSeeAllHeaderBinding, kind: String, defaultList: Boolean, onChange: (Boolean) -> Unit) {
        header.seeAllLayout.isVisible = true
        fun show(list: Boolean) {
            header.seeAllViewList.isSelected = list
            header.seeAllViewGrid.isSelected = !list
            onChange(list)
        }
        header.seeAllViewList.setOnClickListener { Preferences.setSeeAllList(kind, true); show(true) }
        header.seeAllViewGrid.setOnClickListener { Preferences.setSeeAllList(kind, false); show(false) }
        show(Preferences.isSeeAllList(kind, defaultList))
    }

    /** Lays [recycler] out as rows, or a grid of [span] columns with its side gutter. */
    @JvmStatic
    fun applyLayout(recycler: androidx.recyclerview.widget.RecyclerView, list: Boolean, span: Int) {
        val ctx = recycler.context
        recycler.layoutManager = if (list) androidx.recyclerview.widget.LinearLayoutManager(ctx)
            else androidx.recyclerview.widget.GridLayoutManager(ctx, span)
        val side = if (list) 0 else (12 * ctx.resources.displayMetrics.density).toInt()
        recycler.setPadding(side, recycler.paddingTop, side, recycler.paddingBottom)
    }

    /** A long title shrinks and wraps instead of being cut: the tab size for short ones. */
    @JvmStatic
    fun titleSize(title: String): Float = when {
        title.length <= 14 -> 40f
        title.length <= 24 -> 32f
        else -> 26f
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
