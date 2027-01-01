package com.cappielloantonio.tempo.ui.view

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Space after the last row of [list], so that [bar], a search bar that scrolls with it, can stay
 * where it is (up to the very top) however few results are left. It also lets the results be
 * scrolled clear of the keyboard, which doesn't resize the window.
 *
 * Not bottom padding: the list would take that as out of sight, and scroll the bar as you type.
 */
class SearchRoom(private val list: RecyclerView, private val bar: View) : RecyclerView.ItemDecoration() {
    private var wanted = false
    private var room = 0
    private val animator = list.itemAnimator

    init {
        list.addItemDecoration(this)
    }

    /** Call again when the rows change: another one may be last. */
    fun set(on: Boolean) {
        wanted = on
        if (on) resize(maxOf(0, list.height - list.paddingTop - list.paddingBottom - bar.height))
        // Once the rows that replace the space are laid out, or the bar would drop for lack of both.
        else list.post { if (!wanted) resize(0) }
    }

    private fun resize(new: Int) {
        if (new == 0 && room == 0) return
        room = new
        // Animating lays out the old rows first, without the space the new ones need: the bar would
        // jump. Rows moving about at every letter typed are no loss.
        list.itemAnimator = if (new > 0) null else animator
        list.invalidateItemDecorations()
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        if (room > 0 && isInLastRow((view.layoutParams as RecyclerView.LayoutParams).viewLayoutPosition, parent, state)) outRect.bottom = room
    }

    /** Both cells of a grid's last row, or the one without the space would be stretched to match. */
    private fun isInLastRow(position: Int, parent: RecyclerView, state: RecyclerView.State): Boolean {
        val last = state.itemCount - 1
        val grid = parent.layoutManager as? GridLayoutManager
        if (grid == null) return position == last
        fun row(at: Int) = grid.spanSizeLookup.getSpanGroupIndex(at, grid.spanCount)
        return position in maxOf(0, last - grid.spanCount + 1)..last && row(position) == row(last)
    }
}
