package com.cappielloantonio.tempo.ui.menu

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.cappielloantonio.tempo.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/** A small sheet of choices with the current one ticked; the pick goes to the fragment that showed it. */
class OptionPickerSheet : BottomSheetDialogFragment() {
    interface Listener {
        fun onOptionPicked(requestKey: String, index: Int)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.bottom_sheet_option_picker, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        val key = args.getString(KEY).orEmpty()
        val checked = args.getInt(CHECKED, -1)
        view.findViewById<TextView>(R.id.picker_title).text = args.getString(TITLE)
        val options = view.findViewById<LinearLayout>(R.id.picker_options)
        args.getStringArrayList(LABELS).orEmpty().forEachIndexed { i, label ->
            val row = layoutInflater.inflate(R.layout.item_option_picker_row, options, false)
            row.findViewById<TextView>(R.id.picker_row_label).text = label
            row.findViewById<View>(R.id.picker_row_check).isVisible = i == checked
            row.contentDescription = if (i == checked) getString(R.string.menu_option_selected, label) else label
            row.setOnClickListener {
                (parentFragment as? Listener)?.onOptionPicked(key, i)
                dismiss()
            }
            options.addView(row)
        }
    }

    companion object {
        private const val KEY = "key"
        private const val TITLE = "title"
        private const val LABELS = "labels"
        private const val CHECKED = "checked"

        @JvmStatic
        fun show(host: Fragment, key: String, title: String, labels: ArrayList<String>, checked: Int) {
            OptionPickerSheet().apply {
                arguments = bundleOf(KEY to key, TITLE to title, LABELS to labels, CHECKED to checked)
            }.show(host.childFragmentManager, key)
        }
    }
}
