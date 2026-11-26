package com.cappielloantonio.tempo.ui.menu

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.UIUtil

/**
 * The light pill that confirms a menu action at the top of the screen: it rises in, stays two
 * seconds (four with an action such as Undo) and goes. One at a time per window.
 */
object TopToast {
    private const val TAG = "top_toast"
    const val SHOW_MS = 2000L
    const val SHOW_WITH_ACTION_MS = 4000L

    /** On the activity's own window, so it outlives a menu that closes straight after. */
    @JvmStatic
    @JvmOverloads
    fun show(activity: Activity, message: CharSequence, action: CharSequence? = null, onAction: Runnable? = null) =
        show(activity.window.decorView, message, action, onAction)

    /** In the window holding [host], for a menu that stays open (a sheet's like button). */
    @JvmStatic
    @JvmOverloads
    fun show(host: View, message: CharSequence, action: CharSequence? = null, onAction: Runnable? = null, topDp: Int = 24): View? {
        val root = host.rootView as? FrameLayout ?: return null
        root.findViewWithTag<View>(TAG)?.let { root.removeView(it) }
        val context = root.context
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val pill = LinearLayout(context).apply {
            tag = TAG
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_top_toast)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            elevation = dp(10).toFloat()
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        pill.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_toast_check)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(16), dp(16)))
        pill.addView(TextView(context).apply {
            text = message
            textSize = 14f
            typeface = ResourcesCompat.getFont(context, R.font.inter_bold)
            setTextColor(Color.parseColor("#0E0E12"))
            maxLines = 2
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        if (action != null && onAction != null) {
            pill.addView(TextView(context).apply {
                id = R.id.top_toast_action
                text = action
                textSize = 14f
                typeface = ResourcesCompat.getFont(context, R.font.inter_extra_bold)
                setTextColor(UIUtil.getThemeColor(context, androidx.appcompat.R.attr.colorPrimary))
                setPadding(dp(12), dp(4), dp(4), dp(4))
                setOnClickListener {
                    onAction.run()
                    root.removeView(pill)
                }
            })
        }

        val top = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        root.addView(pill, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ).apply {
            topMargin = top + dp(topDp)
            marginStart = dp(16)
            marginEnd = dp(16)
        })
        pill.alpha = 0f
        pill.translationY = -dp(8).toFloat()
        pill.animate().alpha(1f).translationY(0f).setDuration(250).start()
        pill.announceForAccessibility(message)
        pill.postDelayed({
            pill.animate().alpha(0f).setDuration(200).withEndAction { root.removeView(pill) }.start()
        }, if (action != null) SHOW_WITH_ACTION_MS else SHOW_MS)
        return pill
    }
}
