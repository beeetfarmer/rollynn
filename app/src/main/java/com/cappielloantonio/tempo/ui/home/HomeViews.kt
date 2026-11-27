package com.cappielloantonio.tempo.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import kotlin.math.abs

/** Animations are skipped when the system asks for reduced motion. */
internal fun reduceMotion(context: Context): Boolean =
    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * Made for you's deck (HOME_SPEC §4.3): three typographic cards fanned out; Next mix or a
 * swipe left sends the front card to the back.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HomeDeckView(context: Context, private val ui: HomeUi) : FrameLayout(context) {
    class Mix(val name: String, val kind: String, val title: String, val description: String, val colors: IntArray)

    private var mixes: List<Mix> = emptyList()
    var front = 0
        private set
    var onChange: ((Int) -> Unit)? = null
    private val cards = List(3) { card() }
    private val ease = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    init {
        clipChildren = false
        cards.asReversed().forEach { addView(it, LayoutParams(ui.dp(180), ui.dp(220))) }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val swipe = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vx < -600 && abs(vx) > abs(vy)) { next(); return true }
                return false
            }
        })
        setOnTouchListener { _, e -> swipe.onTouchEvent(e) }
    }

    private fun card() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
        elevation = ui.dp(12).toFloat()
        clipToOutline = true
        addView(ui.text(13f, R.font.inter_bold, Color.argb(217, 255, 255, 255)))
        addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        addView(ui.text(34f, R.font.inter_extra_bold, Color.WHITE, lines = 3, spacing = -0.04f).apply { setLineSpacing(0f, 0.92f) })
    }

    fun set(mixes: List<Mix>) {
        this.mixes = mixes
        if (front >= mixes.size) front = 0
        bind(animate = false)
    }

    fun next() {
        if (mixes.size < 2) return
        front = (front + 1) % mixes.size
        bind(animate = !reduceMotion(context))
        onChange?.invoke(front)
    }

    private fun bind(animate: Boolean) {
        cards.forEachIndexed { step, card ->
            val mix = mixes.getOrNull((front + step) % maxOf(1, mixes.size))
            card.visibility = if (mix == null || step >= mixes.size) View.INVISIBLE else View.VISIBLE
            if (mix == null) return@forEachIndexed
            card.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, mix.colors).apply { cornerRadius = ui.dp(18).toFloat() }
            (card.getChildAt(0) as TextView).text = mix.kind
            (card.getChildAt(2) as TextView).text = mix.title
            ViewCompat.setZ(card, (3 - step).toFloat())
            val tx = ui.dp(step * 10).toFloat()
            val ty = ui.dp(step * 6).toFloat()
            val rot = step * 4f
            if (animate) card.animate().translationX(tx).translationY(ty).rotation(rot).setDuration(350).setInterpolator(ease).start()
            else { card.translationX = tx; card.translationY = ty; card.rotation = rot }
        }
    }
}

/** Top played artists as circles sized by plays (HOME_SPEC §4.7). */
@SuppressLint("ViewConstructor")
class HomeBubblesView(context: Context, private val ui: HomeUi) : FrameLayout(context) {
    class Artist(val name: String, val coverArtId: String?, val plays: Long, val open: () -> Unit)

    private var artists: List<Artist> = emptyList()
    private var packedFor = -1

    fun set(artists: List<Artist>) {
        this.artists = artists.sortedByDescending { it.plays }.take(6)
        packedFor = -1
        requestLayout()
        if (width > 0) pack(width)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != packedFor) post { pack(w) }
    }

    private fun pack(w: Int) {
        packedFor = w
        removeAllViews()
        val spots = HomeData.bubbles(artists.map { it.plays }, w / ui.density, 244f)
        artists.zip(spots).forEach { (a, b) ->
            val size = ui.dp(b.size)
            val bubble = FrameLayout(context).apply {
                val image = ui.cover(circle = true).also { ui.load(it, a.coverArtId, CustomGlideRequest.ResourceType.Artist) }
                addView(image, LayoutParams(size, size))
                addView(View(context).apply { background = ui.circle(Color.argb(90, 0, 0, 0)) }, LayoutParams(size, size))
                val labels = ui.vertical().apply {
                    gravity = Gravity.CENTER
                    val big = b.size >= 80
                    addView(ui.text(if (b.size >= 120) 18f else if (big) 14f else 15f, R.font.inter_extra_bold, Color.WHITE, lines = 2).apply {
                        text = if (big) a.name else HomeData.initials(a.name)
                        gravity = Gravity.CENTER
                        setPadding(ui.dp(8), 0, ui.dp(8), 0)
                    })
                    if (big) addView(ui.text(11f, R.font.inter_bold, Color.argb(217, 255, 255, 255)).apply {
                        text = context.resources.getQuantityString(R.plurals.home_plays, a.plays.toInt(), a.plays.toInt())
                        gravity = Gravity.CENTER
                    })
                }
                addView(labels, LayoutParams(size, size))
                elevation = ui.dp(8).toFloat()
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                background = ui.circle(ui.field)
                contentDescription = context.getString(R.string.home_pair, a.name,
                    context.resources.getQuantityString(R.plurals.home_plays, a.plays.toInt(), a.plays.toInt()))
                isClickable = true
                isFocusable = true
                setOnClickListener { a.open() }
            }
            addView(bubble, LayoutParams(size, size).apply { leftMargin = ui.dp(b.x); topMargin = ui.dp(b.y) })
        }
    }
}
