package com.cappielloantonio.tempo.ui.menu

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.core.view.isVisible
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.BottomSheetOptionsBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * A bottom sheet of options for something that isn't a song (a playlist, a folder, a radio station): header,
 * up to three tiles, then cards of rows. Tapping any of them closes the sheet first.
 */
class OptionsSheet(private val context: Context) {
    private class Entry(val label: CharSequence, @DrawableRes val icon: Int, val danger: Boolean, val action: Runnable)

    private var title: CharSequence? = null
    private var subtitle: CharSequence? = null
    private var coverArtId: String? = null
    private var folderCovers: List<String?>? = null
    private var coverType = CustomGlideRequest.ResourceType.Playlist
    private val tiles = ArrayList<Entry>()
    private val groups = arrayListOf(ArrayList<Entry>())
    private var dialog: BottomSheetDialog? = null

    /** [folderCovers] shows a folder's mosaic in place of a cover. */
    @JvmOverloads
    fun header(
        title: CharSequence?,
        subtitle: CharSequence?,
        coverArtId: String? = null,
        folderCovers: List<String?>? = null,
        coverType: CustomGlideRequest.ResourceType = CustomGlideRequest.ResourceType.Playlist,
    ): OptionsSheet {
        this.title = title
        this.subtitle = subtitle
        this.coverArtId = coverArtId
        this.folderCovers = folderCovers
        this.coverType = coverType
        return this
    }

    fun tile(@StringRes label: Int, @DrawableRes icon: Int, action: Runnable): OptionsSheet {
        tiles += Entry(context.getString(label), icon, false, action)
        return this
    }

    @JvmOverloads
    fun row(label: CharSequence, @DrawableRes icon: Int, danger: Boolean = false, action: Runnable): OptionsSheet {
        groups.last() += Entry(label, icon, danger, action)
        return this
    }

    @JvmOverloads
    fun row(@StringRes label: Int, @DrawableRes icon: Int, danger: Boolean = false, action: Runnable): OptionsSheet =
        row(context.getString(label), icon, danger, action)

    /** Starts a new card. */
    fun group(): OptionsSheet {
        if (groups.last().isNotEmpty()) groups += ArrayList<Entry>()
        return this
    }

    fun show() {
        val inflater = LayoutInflater.from(context)
        val bind = BottomSheetOptionsBinding.inflate(inflater)
        bind.optionsTitle.text = title
        bind.optionsSubtitle.text = subtitle
        bind.optionsSubtitle.isVisible = !subtitle.isNullOrBlank()
        val folder = folderCovers
        if (folder != null) {
            bind.optionsCover.isVisible = false
            bind.optionsFolder.isVisible = true
            bind.optionsFolder.setCovers(folder)
        } else {
            CustomGlideRequest.Builder.from(context, coverArtId, coverType).build().into(bind.optionsCover)
        }

        val sheet = BottomSheetDialog(context)
        /** Sets [icon] tinted like the style asks; a tint set by XML doesn't carry over to a drawable set from code. */
        fun icon(view: TextView, icon: Int, top: Boolean) {
            val tint = androidx.core.widget.TextViewCompat.getCompoundDrawableTintList(view)
            val drawable = androidx.core.content.ContextCompat.getDrawable(context, icon)?.mutate()?.also { d ->
                tint?.let { androidx.core.graphics.drawable.DrawableCompat.setTintList(d, it) }
            }
            if (top) view.setCompoundDrawablesRelativeWithIntrinsicBounds(null, drawable, null, null)
            else view.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null)
        }
        fun wire(view: TextView, entry: Entry) {
            view.text = entry.label
            view.contentDescription = entry.label
            view.setOnClickListener {
                sheet.dismiss()
                entry.action.run()
            }
        }
        bind.optionsTiles.isVisible = tiles.isNotEmpty()
        tiles.forEach { entry ->
            val tile = inflater.inflate(R.layout.item_options_tile, bind.optionsTiles, false) as TextView
            icon(tile, entry.icon, top = true)
            wire(tile, entry)
            bind.optionsTiles.addView(tile)
        }
        groups.filter { it.isNotEmpty() }.forEach { rows ->
            val card = inflater.inflate(R.layout.item_options_card, bind.optionsBody, false) as LinearLayout
            rows.forEach { entry ->
                val layout = if (entry.danger) R.layout.item_options_row_danger else R.layout.item_options_row
                val row = inflater.inflate(layout, card, false) as TextView
                icon(row, entry.icon, top = false)
                wire(row, entry)
                card.addView(row)
            }
            bind.optionsBody.addView(card)
        }

        sheet.setContentView(bind.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.setOnDismissListener { if (latest === this) latest = null }
        dialog = sheet
        sheet.show()
        latest = this
    }

    fun dismiss() = dialog?.dismiss()

    @VisibleForTesting
    fun labels(): List<String> = (tiles + groups.flatten()).map { it.label.toString() }

    @VisibleForTesting
    fun icon(label: String): Int = (tiles + groups.flatten()).single { it.label.toString() == label }.icon

    @VisibleForTesting
    fun click(label: String) {
        val entry = (tiles + groups.flatten()).single { it.label.toString() == label }
        dialog?.dismiss()
        entry.action.run()
    }

    @VisibleForTesting
    fun view(): View? = dialog?.findViewById(R.id.options_header)

    companion object {
        /** The sheet on screen, for tests. */
        @VisibleForTesting
        @JvmStatic
        var latest: OptionsSheet? = null
    }
}
