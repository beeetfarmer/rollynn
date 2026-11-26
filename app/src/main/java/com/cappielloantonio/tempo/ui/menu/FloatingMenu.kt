package com.cappielloantonio.tempo.ui.menu

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.UIUtil

/**
 * A small floating menu by [anchor], laid out like the long-press panel (Design/MenuLongPress):
 * label on the left, icon on the right, a tick on the chosen option.
 */
class FloatingMenu(private val anchor: View) {
    private class Entry(val label: CharSequence, @DrawableRes val icon: Int, val checked: Boolean, val danger: Boolean, val action: Runnable)

    private val entries = ArrayList<Entry?>()
    private var window: PopupWindow? = null

    @JvmOverloads
    fun add(label: CharSequence, @DrawableRes icon: Int = 0, checked: Boolean = false, danger: Boolean = false, action: Runnable): FloatingMenu {
        entries += Entry(label, icon, checked, danger, action)
        return this
    }

    @JvmOverloads
    fun add(@StringRes label: Int, @DrawableRes icon: Int = 0, checked: Boolean = false, danger: Boolean = false, action: Runnable): FloatingMenu =
        add(anchor.context.getString(label), icon, checked, danger, action)

    /** A thicker gap between groups of rows. */
    fun separator(): FloatingMenu {
        if (entries.isNotEmpty() && entries.last() != null) entries += null
        return this
    }

    fun show() {
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
        }
        val accent = UIUtil.getThemeColor(context, androidx.appcompat.R.attr.colorPrimary)
        val error = UIUtil.getThemeColor(context, androidx.appcompat.R.attr.colorError)
        val lineColor = ContextCompat.getColor(context, R.color.options_divider)
        var divide = false
        for (entry in entries) {
            if (entry == null) {
                panel.addView(View(context).apply { setBackgroundColor(0x40000000) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (6 * density).toInt()))
                divide = false
                continue
            }
            if (divide) panel.addView(View(context).apply { setBackgroundColor(lineColor) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, density.toInt())))
            divide = true
            val row = LayoutInflater.from(context).inflate(R.layout.item_quick_menu_row, panel, false)
            val tint = when {
                entry.danger -> error
                entry.checked -> accent
                else -> null
            }
            row.findViewById<TextView>(R.id.quick_row_label).apply {
                text = entry.label
                tint?.let(::setTextColor)
                if (entry.checked) typeface = ResourcesCompat.getFont(context, R.font.inter_semi_bold)
            }
            row.findViewById<ImageView>(R.id.quick_row_icon).apply {
                val icon = if (entry.checked) R.drawable.ic_menu_check else entry.icon
                if (icon == 0) visibility = View.GONE else setImageResource(icon)
                tint?.let(::setColorFilter)
            }
            row.isSelected = entry.checked
            row.contentDescription = if (entry.checked) context.getString(R.string.menu_option_selected, entry.label) else entry.label
            row.setOnClickListener {
                window?.dismiss()
                entry.action.run()
            }
            panel.addView(row)
        }

        // Placed by hand rather than showAsDropDown: below the anchor when it fits, otherwise
        // above it (the dock), always inside the visible screen, scrolling if it's taller.
        val frame = android.graphics.Rect().also(anchor::getWindowVisibleDisplayFrame)
        val margin = (12 * density).toInt()
        val gap = (14 * density).toInt()
        val width = minOf((262 * density).toInt(), frame.width() - 2 * margin)
        val scroll = android.widget.ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(panel)
        }
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(frame.height() - 2 * margin, View.MeasureSpec.AT_MOST))
        val anchorAt = IntArray(2).also(anchor::getLocationOnScreen)
        val spot = place(anchorAt[0], anchorAt[1], anchor.width, anchor.height, width, scroll.measuredHeight, frame, margin, gap)

        window = PopupWindow(scroll, width, scroll.measuredHeight, true).apply {
            setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.bg_floating_menu))
            elevation = 24 * density
            animationStyle = R.style.FloatingMenuAnimation
            setOnDismissListener { if (latest === this@FloatingMenu) latest = null }
        }
        window!!.showAtLocation(anchor, Gravity.TOP or Gravity.START, spot.x, spot.y)
        latest = this
    }

    /** The menu's content, for tests. */
    @VisibleForTesting
    fun content(): View? = window?.contentView

    fun dismiss() = window?.dismiss()

    @VisibleForTesting
    fun labels(): List<String> = entries.filterNotNull().map { it.label.toString() }

    @VisibleForTesting
    fun checked(): List<String> = entries.filterNotNull().filter { it.checked }.map { it.label.toString() }

    @VisibleForTesting
    fun click(label: String) {
        val entry = entries.filterNotNull().single { it.label.toString() == label }
        window?.dismiss()
        entry.action.run()
    }

    companion object {
        /**
         * Where a [width] × [height] menu goes for an anchor at ([x], [y]) sized [w] × [h]: lined up
         * with the anchor's nearer side, below it if there's room, else above, inside [frame].
         */
        @JvmStatic
        fun place(x: Int, y: Int, w: Int, h: Int, width: Int, height: Int, frame: android.graphics.Rect, margin: Int, gap: Int): android.graphics.Point {
            val alignEnd = x + w / 2 > frame.centerX()
            val left = (if (alignEnd) x + w - width else x).coerceIn(frame.left + margin, maxOf(frame.left + margin, frame.right - margin - width))
            val below = y + h + gap
            val top = if (below + height <= frame.bottom - margin) below else y - gap - height
            return android.graphics.Point(left, top.coerceIn(frame.top + margin, maxOf(frame.top + margin, frame.bottom - margin - height)))
        }

        /** The menu on screen, for tests. */
        @VisibleForTesting
        @JvmStatic
        var latest: FloatingMenu? = null
    }
}
