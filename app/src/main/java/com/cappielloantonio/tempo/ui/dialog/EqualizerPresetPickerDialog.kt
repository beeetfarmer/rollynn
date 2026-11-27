package com.cappielloantonio.tempo.ui.dialog

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.BaseMediaService
import com.cappielloantonio.tempo.service.EqualizerManager
import com.cappielloantonio.tempo.model.EqualizerPreset
import com.cappielloantonio.tempo.util.Preferences
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * The player's preset switcher, in the same sheet as the sleep timer and speed pickers: Off, Auto
 * (by genre) and every preset with the current one ticked, then a way into the full equaliser.
 * Picking applies to what is playing at once.
 */
class EqualizerPresetPickerDialog : BottomSheetDialogFragment() {

    fun interface OnEditPresetsListener {
        fun onEditPresets()
    }

    var editListener: OnEditPresetsListener? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.bottom_sheet_option_picker, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val presets = presets()
        view.findViewById<TextView>(R.id.picker_title).setText(R.string.equalizer_preset_dialog_title)
        val options = view.findViewById<LinearLayout>(R.id.picker_options)
        val checked = selected(presets)
        labels(presets).forEachIndexed { i, label ->
            options.addView(row(options, label, i == checked) {
                pick(i, presets)
                dismiss()
            })
        }
        // The way into the full equaliser sits in a card of its own, as in the other sheets.
        val edit = layoutInflater.inflate(R.layout.bottom_sheet_option_picker, view as ViewGroup, false)
            .findViewById<LinearLayout>(R.id.picker_options)
        (edit.parent as ViewGroup).removeView(edit)
        edit.addView(row(edit, getString(R.string.equalizer_preset_dialog_edit), false, chevron = true) {
            dismiss()
            editListener?.onEditPresets()
        })
        view.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (12 * resources.displayMetrics.density).toInt()
        })
    }

    private fun row(parent: ViewGroup, label: String, ticked: Boolean, chevron: Boolean = false, onClick: () -> Unit): View {
        val row = layoutInflater.inflate(R.layout.item_option_picker_row, parent, false)
        row.findViewById<TextView>(R.id.picker_row_label).text = label
        val mark = row.findViewById<ImageView>(R.id.picker_row_check)
        if (chevron) {
            mark.setImageResource(R.drawable.ic_menu_chevron)
            mark.alpha = 0.45f
            mark.imageTintList = android.content.res.ColorStateList.valueOf(
                com.google.android.material.color.MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurface))
        }
        mark.isVisible = ticked || chevron
        row.contentDescription = if (ticked) getString(R.string.menu_option_selected, label) else label
        row.setOnClickListener { onClick() }
        return row
    }

    private fun pick(which: Int, presets: List<EqualizerPreset>) {
        when (which) {
            0 -> Preferences.setEqualizerEnabled(false)
            1 -> {
                Preferences.setEqualizerEnabled(true)
                Preferences.setEqualizerAutoByGenre(true)
            }
            else -> {
                Preferences.setEqualizerEnabled(true)
                Preferences.setEqualizerAutoByGenre(false)
                Preferences.setActiveEqualizerPresetId(presets[which - 2].id())
            }
        }
        requireContext().sendBroadcast(Intent(BaseMediaService.ACTION_APPLY_EQUALIZER).setPackage(requireContext().packageName))
    }

    private fun labels(presets: List<EqualizerPreset>) =
        listOf(getString(R.string.equalizer_preset_off), getString(R.string.equalizer_preset_auto)) + presets.map { it.name }

    companion object {
        /** The device's presets then the custom ones; none when the device has no equaliser. */
        @JvmStatic
        fun presets(): List<EqualizerPreset> {
            val capabilities = EqualizerManager.queryCapabilities() ?: return emptyList()
            return capabilities.devicePresets + Preferences.getCustomEqualizerPresets()
        }

        /** Which row is ticked: Off, Auto, or the active preset (two rows down). */
        @JvmStatic
        fun selected(presets: List<EqualizerPreset>): Int = when {
            !Preferences.isEqualizerEnabled() -> 0
            Preferences.isEqualizerAutoByGenre() -> 1
            else -> presets.indexOfFirst { it.id() == Preferences.getActiveEqualizerPresetId() }.let { if (it >= 0) it + 2 else 0 }
        }
    }
}
