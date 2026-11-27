package com.cappielloantonio.tempo.ui.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.R as M

/** Small builders for Home's views, in the app's theme colours so light, dark and both flavours hold. */
class HomeUi(val context: Context) {
    val density = context.resources.displayMetrics.density
    fun dp(value: Number) = (value.toFloat() * density + 0.5f).toInt()

    private fun attr(id: Int) = UIUtil.getThemeColor(context, id)
    val text = attr(M.attr.colorOnSurface)
    val subtle = attr(M.attr.colorOnSurfaceVariant)
    val accent = attr(M.attr.colorPrimary)
    val onAccent = attr(M.attr.colorOnPrimary)
    val surface = attr(M.attr.colorSurface)
    val card = attr(M.attr.colorSurfaceContainer)
    val field = attr(M.attr.colorSurfaceContainerHigh)
    val danger = attr(M.attr.colorError)
    val warm = ContextCompat.getColor(context, R.color.home_warm)
    fun fade(color: Int, alpha: Float) = ColorUtils.setAlphaComponent(color, (alpha * 255).toInt())

    /** [from] moved [amount] of the way towards [to]. */
    fun blend(from: Int, to: Int, amount: Float) = ColorUtils.blendARGB(from, to, amount)

    fun font(@FontRes font: Int): Typeface? = ResourcesCompat.getFont(context, font)

    fun text(sp: Float, @FontRes font: Int = R.font.inter_medium, color: Int = text, lines: Int = 1, spacing: Float = 0f) =
        TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            typeface = font(font)
            setTextColor(color)
            includeFontPadding = false
            letterSpacing = spacing
            if (lines > 0) {
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
            }
        }

    fun rounded(color: Int, radiusDp: Number, strokeColor: Int? = null, strokeDp: Float = 0f, dashDp: Float = 0f) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(strokeDp).coerceAtLeast(1), strokeColor, dp(dashDp).toFloat(), dp(dashDp * 0.7f).toFloat())
        }

    fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    /** A square cover with rounded corners (or a circle), filled by [load]. */
    fun cover(radiusDp: Number = 10, circle: Boolean = false) = ShapeableImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        shapeAppearanceModel = ShapeAppearanceModel.builder().run {
            if (circle) setAllCornerSizes(com.google.android.material.shape.RelativeCornerSize(0.5f)) else setAllCornerSizes(dp(radiusDp).toFloat())
        }.build()
        setBackgroundColor(field)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /**
     * Loads a cover into one of Home's [cover] views. Those crop and round the art themselves,
     * so Glide's crop and rounding are skipped: that lets the art decode straight into GPU
     * memory as a hardware bitmap. Home holds dozens of covers at once (carousels keep their
     * off-screen cards), and as software bitmaps every one was uploaded to the GPU again each
     * time the player closed over Home, stalling that frame for a fifth of a second.
     */
    fun load(view: ImageView, coverArtId: String?, type: CustomGlideRequest.ResourceType = CustomGlideRequest.ResourceType.Album) {
        request(coverArtId, type).into(view)
    }

    internal fun request(coverArtId: String?, type: CustomGlideRequest.ResourceType) =
        CustomGlideRequest.Builder.from(context, coverArtId, type).build()
            .dontTransform()
            .set(com.bumptech.glide.load.resource.bitmap.Downsampler.ALLOW_HARDWARE_CONFIG, true)

    fun icon(@DrawableRes icon: Int, color: Int, sizeDp: Int = 24): ImageView = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(color)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun drawable(@DrawableRes icon: Int, color: Int, sizeDp: Int): Drawable? =
        ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
            setTint(color)
            setBounds(0, 0, dp(sizeDp), dp(sizeDp))
        }

    /** A rounded button with a label and an optional icon before it. */
    fun pill(label: CharSequence, bg: Int, fg: Int, heightDp: Int = 36, sp: Float = 14f, @DrawableRes icon: Int = 0, padDp: Int = 16) =
        text(sp, R.font.inter_bold, fg).apply {
            text = label
            gravity = Gravity.CENTER
            minHeight = dp(heightDp)
            setPadding(dp(padDp), 0, dp(padDp), 0)
            background = rounded(bg, heightDp / 2f)
            if (icon != 0) {
                setCompoundDrawablesRelative(drawable(icon, fg, 14), null, null, null)
                compoundDrawablePadding = dp(6)
            }
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(context, R.drawable.ripple_rounded)
        }

    /** A round icon button. */
    fun roundButton(@DrawableRes icon: Int, bg: Int, fg: Int, sizeDp: Int = 44, iconDp: Int = 18, label: CharSequence) =
        FrameLayout(context).apply {
            background = circle(bg)
            contentDescription = label
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(context, R.drawable.ripple_oval)
            addView(this@HomeUi.icon(icon, fg, iconDp), FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    fun vertical(gapDp: Int = 0) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        if (gapDp > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = gap(gapDp) }
    }

    fun horizontal(gapDp: Int = 0) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        if (gapDp > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = gap(gapDp) }
    }

    private fun gap(dpSize: Int) = GradientDrawable().apply { setSize(dp(dpSize), dp(dpSize)); setColor(0) }

    /** A sideways scroller with the page's 20 dp side padding. */
    fun scroller(content: View) = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(dp(20), 0, dp(20), 0)
        addView(content)
    }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    /** Clickable with the theme's ripple. */
    fun View.tappable(label: CharSequence? = null, action: (View) -> Unit): View {
        isClickable = true
        isFocusable = true
        if (foreground == null) foreground = ContextCompat.getDrawable(context, R.drawable.ripple_rounded)
        if (label != null) contentDescription = label
        setOnClickListener(action)
        return this
    }
}
