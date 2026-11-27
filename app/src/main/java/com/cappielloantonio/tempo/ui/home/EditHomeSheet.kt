package com.cappielloantonio.tempo.ui.home

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.PathParser
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** A section's 36 × 28 layout sketch (HOME_SPEC §5). */
@SuppressLint("ViewConstructor")
class HomeGlyphView(context: Context, private val ui: HomeUi) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.fade(ui.text, 0.55f) }
    private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.field }
    private var path: Path? = null
    private val drawn = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun set(glyph: String) {
        path = runCatching { PathParser.createPathFromPathData(glyph) }.getOrNull()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val r = ui.dp(8).toFloat()
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, box)
        val p = path ?: return
        val scale = minOf((width - ui.dp(8)) / 36f, (height - ui.dp(8)) / 28f)
        drawn.reset()
        p.transform(Matrix().apply { setScale(scale, scale); postTranslate((width - 36 * scale) / 2, (height - 28 * scale) / 2) }, drawn)
        canvas.drawPath(drawn, paint)
    }
}

/**
 * Edit Home (HOME_SPEC §5): starting layouts, the sections on Home (hide, move up or down, or
 * drag), the ones that aren't (add), and Reset. Every change is saved and shown on Home behind
 * the sheet at once.
 */
class EditHomeSheet private constructor(private val context: Context) {
    private val ui = HomeUi(context)
    private val dialog = BottomSheetDialog(context)
    private val adapter = Adapter()
    private val list = RecyclerView(context)
    private var shown = HomeLayout.current()
    private var glow: HomeSection? = null

    private sealed class Row {
        object Header : Row()
        object Presets : Row()
        object OnTitle : Row()
        data class On(val section: HomeSection) : Row()
        object MoreTitle : Row()
        data class Off(val section: HomeSection) : Row()
        object AllOn : Row()
        object Reset : Row()
    }

    private var rows: List<Row> = emptyList()

    private fun build(): List<Row> = buildList {
        add(Row.Header); add(Row.Presets); add(Row.OnTitle)
        shown.forEach { add(Row.On(it)) }
        add(Row.MoreTitle)
        val hidden = HomeLayout.hidden(shown)
        if (hidden.isEmpty()) add(Row.AllOn) else hidden.forEach { add(Row.Off(it)) }
        add(Row.Reset)
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun refresh() {
        rows = build()
        adapter.notifyDataSetChanged()
    }

    /** Saves [next], redraws, and says what happened for TalkBack. */
    private fun apply(next: List<HomeSection>, announce: String? = null, moved: HomeSection? = null) {
        shown = next
        HomeLayout.set(next)
        glow = moved
        refresh()
        if (announce != null) list.announceForAccessibility(announce)
        if (moved != null) list.postDelayed({ if (glow == moved) { glow = null; refresh() } }, 1000)
    }

    private fun name(s: HomeSection) = context.getString(s.title)

    private fun move(s: HomeSection, by: Int) {
        val from = shown.indexOf(s)
        val to = from + by
        if (to !in shown.indices) return
        apply(HomeLayout.move(shown, from, to), context.getString(R.string.home_edit_moved, name(s), to + 1), s)
    }

    private fun show() {
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        list.clipToPadding = false
        list.setPadding(0, 0, 0, ui.dp(24))
        drag.attachToRecyclerView(list)
        refresh()
        dialog.setContentView(list)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return@setOnShowListener
            sheet.layoutParams = sheet.layoutParams.apply { height = (context.resources.displayMetrics.heightPixels * 0.88f).toInt() }
            dialog.behavior.peekHeight = sheet.layoutParams.height
        }
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.setOnDismissListener { if (latest === this) latest = null }
        dialog.show()
        latest = this
    }

    /**
     * Dragging the handle reorders the sections on Home; the change is saved on release. The
     * sheet is held still meanwhile, or it would take the drag (and the list's auto-scroll) and
     * slide itself down instead.
     */
    internal val dragCallback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        private var start: List<HomeSection>? = null
        override fun isLongPressDragEnabled() = false
        override fun getMovementFlags(rv: RecyclerView, vh: RecyclerView.ViewHolder) =
            if (rows.getOrNull(vh.bindingAdapterPosition) is Row.On) super.getMovementFlags(rv, vh) else 0

        override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = vh.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (rows.getOrNull(to) !is Row.On) return false
            if (start == null) start = shown
            rows = rows.toMutableList().apply { add(to, removeAt(from)) }
            shown = rows.filterIsInstance<Row.On>().map { it.section }
            adapter.notifyItemMoved(from, to)
            return true
        }

        override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(vh, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) holdSheet(true)
        }

        override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
            super.clearView(rv, vh)
            holdSheet(false)
            val before = start ?: return
            start = null
            val section = (rows.getOrNull(vh.bindingAdapterPosition) as? Row.On)?.section
            if (before != shown && section != null) {
                rv.post { apply(shown, context.getString(R.string.home_edit_moved, name(section), shown.indexOf(section) + 1), section) }
            }
        }
    }
    private val drag = ItemTouchHelper(dragCallback)

    /** Stops the sheet itself from being dragged while a row is. */
    private fun holdSheet(hold: Boolean) {
        dialog.behavior.isDraggable = !hold
    }

    private inner class Holder(val root: ViewGroup) : RecyclerView.ViewHolder(root)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(FrameLayout(context).apply { layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) })

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.root.removeAllViews()
            holder.root.addView(when (val row = rows[position]) {
                Row.Header -> header()
                Row.Presets -> presets()
                Row.OnTitle -> title(R.string.home_edit_on, context.resources.getQuantityString(R.plurals.home_edit_on_count, shown.size, shown.size))
                is Row.On -> onRow(row.section, holder)
                Row.MoreTitle -> HomeLayout.hidden(shown).size.let { title(R.string.home_edit_more, context.resources.getQuantityString(R.plurals.home_edit_hidden_count, it, it)) }
                is Row.Off -> offRow(row.section)
                Row.AllOn -> ui.text(14f, R.font.inter_medium, ui.subtle, lines = 2).apply {
                    setText(R.string.home_edit_all_on)
                    setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8))
                }
                Row.Reset -> reset()
            })
        }
    }

    private fun header() = ui.horizontal().apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ui.dp(20), ui.dp(8), ui.dp(16), ui.dp(12))
        addView(ui.vertical().apply {
            addView(ui.text(22f, R.font.inter_extra_bold, spacing = -0.02f).apply {
                setText(R.string.home_edit_title)
                ViewCompat.setAccessibilityHeading(this, true)
            })
            addView(ui.text(13f, R.font.inter_medium, ui.subtle, lines = 2).apply { setText(R.string.home_edit_subtitle) }, ui.lp().apply { topMargin = ui.dp(4) })
        }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ui.pill(context.getString(R.string.home_edit_done), ui.accent, ui.onAccent).apply {
            id = R.id.home_edit_done
            setOnClickListener { dialog.dismiss() }
        }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)))
    }

    private fun presets() = ui.vertical().apply {
        setPadding(0, ui.dp(4), 0, ui.dp(12))
        addView(ui.text(13f, R.font.inter_bold, ui.subtle).apply {
            setText(R.string.home_edit_starting_layouts)
            setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(10))
        })
        val row = ui.horizontal(8)
        val current = HomeLayout.preset(shown)
        HomePreset.values().forEach { p ->
            val on = p == current
            row.addView(ui.pill(context.getString(p.label), if (on) ui.text else ui.field, if (on) ui.surface else ui.text, sp = 13f, padDp = 14).apply {
                isSelected = on
                ViewCompat.setStateDescription(this, if (on) context.getString(R.string.menu_option_selected, text) else null)
                setOnClickListener { apply(p.sections, context.getString(p.label)) }
            }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)))
        }
        addView(ui.scroller(row))
    }

    private fun title(text: Int, count: String) = ui.horizontal().apply {
        gravity = Gravity.BOTTOM
        setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(8))
        addView(ui.text(17f, R.font.inter_extra_bold).apply { setText(text); ViewCompat.setAccessibilityHeading(this, true) }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ui.text(13f, R.font.inter_semi_bold, ui.subtle).apply { this.text = count })
    }

    private fun sectionText(s: HomeSection) = ui.vertical().apply {
        addView(ui.text(15f, R.font.inter_bold, lines = 2).apply { setText(s.title) })
        addView(ui.text(12f, R.font.inter_medium, ui.subtle, lines = 2).apply { setText(s.description) }, ui.lp().apply { topMargin = ui.dp(3) })
    }

    private fun glyph(s: HomeSection) = HomeGlyphView(context, ui).apply { set(s.glyph) }

    private fun iconButton(icon: Int, bg: Int, fg: Int, label: String, enabled: Boolean = true, action: () -> Unit) =
        ui.roundButton(icon, bg, fg, sizeDp = 36, iconDp = 18, label = label).apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.3f
            setOnClickListener { action() }
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun onRow(s: HomeSection, holder: Holder): View {
        val i = shown.indexOf(s)
        val row = ui.horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(8))
            background = ui.rounded(if (glow == s) ui.fade(ui.accent, 0.18f) else ui.card, 14)
        }
        row.addView(iconButton(R.drawable.ic_home_minus, ui.fade(ui.danger, 0.16f), ui.danger, context.getString(R.string.home_edit_hide, name(s))) {
            apply(HomeLayout.hide(shown, s), context.getString(R.string.home_edit_hidden, name(s)))
        })
        row.addView(glyph(s), LinearLayout.LayoutParams(ui.dp(44), ui.dp(34)).apply { marginStart = ui.dp(10) })
        row.addView(sectionText(s), ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(4) })
        row.addView(iconButton(R.drawable.ic_home_chevron_up, 0, ui.text, context.getString(R.string.home_edit_move_up, name(s)), i > 0) { move(s, -1) })
        row.addView(iconButton(R.drawable.ic_home_chevron_down, 0, ui.text, context.getString(R.string.home_edit_move_down, name(s)), i < shown.size - 1) { move(s, 1) })
        row.addView(ui.icon(R.drawable.ic_home_drag, ui.fade(ui.text, 0.5f), 22).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    holdSheet(true)
                    drag.startDrag(holder)
                }
                false
            }
        }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(48)))
        if (glow == s && !reduceMotion(context)) ValueAnimator.ofFloat(0.18f, 0f).apply {
            duration = 1000
            addUpdateListener { row.background = ui.rounded(ui.blend(ui.card, ui.accent, it.animatedValue as Float), 14) }
            start()
        }
        // TalkBack users move rows with actions instead of dragging.
        if (i > 0) ViewCompat.addAccessibilityAction(row, context.getString(R.string.home_edit_move_up, name(s))) { _, _ -> move(s, -1); true }
        if (i < shown.size - 1) ViewCompat.addAccessibilityAction(row, context.getString(R.string.home_edit_move_down, name(s))) { _, _ -> move(s, 1); true }
        return FrameLayout(context).apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4)); addView(row) }
    }

    private fun offRow(s: HomeSection): View {
        val row = ui.horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
            background = ui.rounded(ui.card, 14)
        }
        row.addView(glyph(s), LinearLayout.LayoutParams(ui.dp(44), ui.dp(34)))
        row.addView(sectionText(s), ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(8) })
        row.addView(iconButton(R.drawable.ic_home_plus, ui.accent, ui.onAccent, context.getString(R.string.home_edit_add, name(s))) {
            apply(HomeLayout.add(shown, s), context.getString(R.string.home_edit_added, name(s)), s)
        })
        return FrameLayout(context).apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4)); addView(row) }
    }

    private fun reset() = FrameLayout(context).apply {
        setPadding(ui.dp(16), ui.dp(20), ui.dp(16), 0)
        addView(ui.pill(context.getString(R.string.home_edit_reset), ui.field, ui.text, heightDp = 48).apply {
            id = R.id.home_edit_reset
            setOnClickListener { apply(HomeLayout.DEFAULTS, context.getString(R.string.home_edit_reset)) }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)))
    }

    companion object {
        /** The sheet on screen, for tests. */
        @JvmStatic
        var latest: EditHomeSheet? = null
            private set

        @JvmStatic
        fun show(fragment: Fragment) = EditHomeSheet(fragment.requireContext()).show()
    }

    // For tests.
    internal val view: RecyclerView get() = list
    internal val sheetDraggable get() = dialog.behavior.isDraggable
    internal fun dismiss() = dialog.dismiss()
}

