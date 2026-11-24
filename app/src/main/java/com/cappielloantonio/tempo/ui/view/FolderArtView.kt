package com.cappielloantonio.tempo.ui.view

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import com.bumptech.glide.Glide
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.R as MaterialR

/**
 * A folder's artwork: a 2×2 mosaic of the first four covers inside it, under a folder "tab".
 * Everything scales with the view's width, so one view serves the 60 dp row, the grid cell and
 * the folder screen. The gaps between cells show whatever is behind the view.
 */
class FolderArtView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ViewGroup(context, attrs) {

    private val surface = UIUtil.getThemeColor(context, MaterialR.attr.colorSurfaceContainerHigh)
    private val tab = View(context)
    private val cells = List(4) {
        ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(surface)
            clipToOutline = true
        }
    }
    private val icon = ImageView(context).apply {
        setImageResource(R.drawable.ic_folder)
        setColorFilter(UIUtil.getThemeColor(context, MaterialR.attr.colorPrimary))
    }
    private var radius = 0f

    init {
        val onSurface = UIUtil.getThemeColor(context, MaterialR.attr.colorOnSurface)
        tab.background = GradientDrawable().apply { setColor(ColorUtils.setAlphaComponent(onSurface, 41)) }
        addView(tab)
        cells.forEach(::addView)
        addView(icon)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Shows [covers] (up to four). Missing cells keep the surface colour; none at all shows a folder icon. */
    fun setCovers(covers: List<String?>) {
        cells.forEachIndexed { i, cell ->
            Glide.with(cell).clear(cell)
            if (i < covers.size) {
                CustomGlideRequest.Builder.from(context, covers[i], CustomGlideRequest.ResourceType.Playlist)
                    .build().into(cell)
            }
        }
        icon.visibility = if (covers.isEmpty()) VISIBLE else GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val exact = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) getChildAt(i).measure(exact, exact)
        setMeasuredDimension(size, size)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val size = r - l
        // Proportions from the design's 60 dp art: 6 dp tab inset, 8 dp tab, mosaic 5 dp lower.
        val inset = (size * 0.1f).toInt()
        val tabHeight = (size * 0.13f).toInt()
        val offset = (size * 0.083f).toInt()
        radius = size * 0.16f
        (tab.background as GradientDrawable).cornerRadii =
            floatArrayOf(radius * 0.6f, radius * 0.6f, radius * 0.6f, radius * 0.6f, 0f, 0f, 0f, 0f)
        tab.layout(inset, 0, size - inset, tabHeight)

        val grid = size - offset
        val spacing = maxOf(2, size / 60)
        val cell = (grid - spacing) / 2
        cells.forEachIndexed { i, view ->
            val x = (i % 2) * (grid - cell)
            val y = offset + (i / 2) * (grid - cell)
            view.layout(x, y, x + cell, y + cell)
            view.outlineProvider = outerCorner(i, cell)
        }
        val iconSize = grid / 3
        val cx = size / 2
        val cy = offset + grid / 2
        icon.layout(cx - iconSize / 2, cy - iconSize / 2, cx + iconSize / 2, cy + iconSize / 2)
    }

    /** Rounds only the cell's outer corner, so the four together read as one rounded square. */
    private fun outerCorner(index: Int, cell: Int) = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val r = radius.toInt() + 1
            val left = if (index % 2 == 0) 0 else -r
            val right = if (index % 2 == 0) cell + r else cell
            val top = if (index < 2) 0 else -r
            val bottom = if (index < 2) cell + r else cell
            outline.setRoundRect(left, top, right, bottom, radius)
        }
    }
}
