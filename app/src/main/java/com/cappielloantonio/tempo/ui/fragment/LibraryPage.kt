package com.cappielloantonio.tempo.ui.fragment

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.util.LikedSongs
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** What Albums, Artists and Downloads share: the "‹ Library" link, sort pills and the A–Z rail. */
object LibraryPage {
    /** "‹ Library" when opened from Library; nothing when the page is a tab of its own. */
    @JvmStatic
    fun bindBackLink(fragment: Fragment, back: TextView) {
        val fromLibrary = fragment.findNavController().previousBackStackEntry?.destination?.id == R.id.libraryFragment
        back.isVisible = fromLibrary
        back.text = fragment.getString(R.string.tab_title_library)
        back.contentDescription = fragment.getString(R.string.playlist_back_to, back.text)
        back.setOnClickListener { fragment.findNavController().popBackStack() }
    }

    /** One pill per label, [selected] lit; [onPick] gets the label's index. */
    @JvmStatic
    fun bindPills(group: ChipGroup, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
        group.removeAllViews()
        val inflater = LayoutInflater.from(group.context)
        labels.forEachIndexed { i, label ->
            val chip = inflater.inflate(R.layout.item_sort_pill, group, false) as Chip
            chip.id = View.generateViewId()
            chip.text = label
            chip.isChecked = i == selected
            chip.setOnClickListener { if (chip.isChecked) onPick(i) else chip.isChecked = true }
            group.addView(chip)
        }
    }

    /** The section a name files under: its first letter, "The " ignored, accents folded; "#" otherwise. */
    @JvmStatic
    fun letter(name: String?): String {
        val key = LikedSongs.normalize(name.orEmpty().trim().removePrefix("The ").removePrefix("the "))
        val c = key.firstOrNull()?.uppercaseChar() ?: return "#"
        return if (c in 'A'..'Z') c.toString() else "#"
    }

    /** The A–Z rail down the right edge; tapping a letter calls [onPick] with it. */
    @JvmStatic
    fun bindRail(rail: LinearLayout, letters: List<String>, onPick: (String) -> Unit) {
        rail.removeAllViews()
        rail.isVisible = letters.size > 1
        val color = UIUtil.getThemeColor(rail.context, androidx.appcompat.R.attr.colorPrimary)
        letters.forEach { l ->
            rail.addView(TextView(rail.context).apply {
                text = l
                gravity = Gravity.CENTER
                textSize = 10f
                typeface = ResourcesCompat.getFont(context, R.font.inter_extra_bold)
                setTextColor(color)
                contentDescription = context.getString(R.string.library_jump_to, l)
                setOnClickListener { onPick(l) }
                layoutParams = LinearLayout.LayoutParams((22 * resources.displayMetrics.density).toInt(), (16 * resources.displayMetrics.density).toInt())
            })
        }
    }
}
