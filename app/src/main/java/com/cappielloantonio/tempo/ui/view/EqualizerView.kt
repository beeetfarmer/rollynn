package com.cappielloantonio.tempo.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.cappielloantonio.tempo.util.UIUtil
import kotlin.math.PI
import kotlin.math.sin

/**
 * Three bars bouncing over the now-playing song's cover. Still while paused, or when the system
 * asks for less motion.
 */
class EqualizerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UIUtil.getThemeColor(context, com.google.android.material.R.attr.colorPrimary)
    }
    private val density = resources.displayMetrics.density
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    /** Bounces while true. */
    var playing = false
        set(value) {
            field = value
            update()
        }

    private fun update() {
        val animate = playing && isAttachedToWindow && isShown && !BlobBackgroundView.reduceMotion(context)
        if (animate && !animator.isStarted) animator.start()
        if (!animate) {
            animator.cancel()
            phase = 0f
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        update()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        update()
    }

    override fun onDraw(canvas: Canvas) {
        val bar = 3 * density
        val gap = 3 * density
        val total = 3 * bar + 2 * gap
        var x = (width - total) / 2
        val bottom = (height + 14 * density) / 2
        val max = 14 * density
        for (i in 0 until 3) {
            // Scale 0.35 ↔ 1, each bar a third of a cycle behind the last; mid-height when still.
            val scale = if (animator.isRunning) 0.675f + 0.325f * sin(2 * PI * (phase - i / 3f)).toFloat() else 0.35f + 0.25f * i
            canvas.drawRoundRect(x, bottom - max * scale, x + bar, bottom, bar / 2, bar / 2, paint)
            x += bar + gap
        }
    }
}
