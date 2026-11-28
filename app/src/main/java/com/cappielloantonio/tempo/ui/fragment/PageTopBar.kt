package com.cappielloantonio.tempo.ui.fragment

import android.content.res.ColorStateList
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.ViewPageTopBarBinding

/** "‹ Back" and ⋯ over a page's artwork, as on playlists. */
object PageTopBar {
    @JvmStatic
    fun bind(fragment: Fragment, bar: ViewPageTopBarBinding, onMore: View.OnClickListener) {
        bar.pageBack.text = ImmersivePage.backLabel(fragment)
        bar.pageBack.contentDescription = fragment.getString(R.string.playlist_back_to, bar.pageBack.text)
        bar.pageBack.setOnClickListener { fragment.findNavController().popBackStack() }
        bar.pageMore.contentDescription = fragment.getString(R.string.menu_more_options)
        bar.pageMore.setOnClickListener(onMore)
    }

    /** Recolours the bar to [color], the colour that reads on the artwork. */
    @JvmStatic
    fun tint(bar: ViewPageTopBarBinding, color: Int) {
        val tint = ColorStateList.valueOf(color)
        bar.pageBack.setTextColor(color)
        TextViewCompat.setCompoundDrawableTintList(bar.pageBack, tint)
        bar.pageMore.imageTintList = tint
        bar.pageMore.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 40))
    }
}
