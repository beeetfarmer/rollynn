package com.cappielloantonio.tempo.ui.adapter

import android.view.View
import androidx.core.view.isVisible
import com.cappielloantonio.tempo.R

/** The playlist row (cover, title, subtitle, "…") reused for albums and videos in the list layout. */
object MediaRows {
    /** Hides the parts only playlists and folders use; [wide] makes the cover 16:9 for videos. */
    @JvmStatic
    @JvmOverloads
    fun prepare(row: View, wide: Boolean = false) {
        row.findViewById<View>(R.id.row_title_icon).isVisible = false
        row.findViewById<View>(R.id.row_chevron).isVisible = false
        row.findViewById<View>(R.id.row_downloaded).isVisible = false
        if (wide) {
            val frame = row.findViewById<View>(R.id.row_cover).parent as View
            val d = row.resources.displayMetrics.density
            frame.layoutParams = frame.layoutParams.apply { width = (106 * d).toInt(); height = (60 * d).toInt() }
            row.findViewById<View>(R.id.row_more).isVisible = false
        }
    }
}
