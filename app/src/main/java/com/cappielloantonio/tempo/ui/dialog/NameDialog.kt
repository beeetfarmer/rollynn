package com.cappielloantonio.tempo.ui.dialog

import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.core.graphics.ColorUtils
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.DialogNameEntryBinding
import com.cappielloantonio.tempo.util.UIUtil
import com.google.android.material.R as MaterialR

/**
 * A full-screen page for naming a new playlist or folder (or renaming one), in the Add to
 * Playlist style: Cancel and a title on top, one field, and a button at the bottom.
 */
class NameDialog : DialogFragment() {
    /** Gets the name and, for a playlist, whether to make it public. */
    fun interface Callback {
        fun onConfirm(name: String, isPublic: Boolean)
    }

    private var callback: Callback? = null
    private var _bind: DialogNameEntryBinding? = null
    private val bind get() = _bind!!
    private val args get() = requireArguments()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The callback doesn't survive the screen being recreated, so neither does the page.
        if (callback == null) dismissAllowingStateLoss()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        Dialog(requireContext(), R.style.AddToPlaylistDialog).apply {
            window?.let {
                WindowCompat.setDecorFitsSystemWindows(it, false)
                it.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _bind = DialogNameEntryBinding.inflate(inflater, container, false)
        return bind.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bind.nameTitle.setText(args.getInt(TITLE))
        bind.nameLabel.setText(args.getInt(LABEL))
        bind.nameField.setHint(args.getInt(HINT))
        bind.nameCta.setText(args.getInt(BUTTON))
        bind.namePublic.isVisible = args.getBoolean(PUBLIC)
        if (savedInstanceState == null) args.getString(NAME)?.let {
            bind.nameField.setText(it)
            bind.nameField.setSelection(it.length)
        }
        bind.nameField.requestFocus()
        bind.nameField.doAfterTextChanged { render() }
        // The keyboard's Done only closes the keyboard: nothing is made until the button is tapped.
        bind.nameField.setOnEditorActionListener { field, _, _ ->
            field.clearFocus()
            requireContext().getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
            true
        }
        bind.nameCancel.setOnClickListener { dismiss() }
        bind.nameCta.setOnClickListener { confirm() }
        fitSystemBars()
        render()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _bind = null
    }

    private fun name(): String = bind.nameField.text.toString().trim()

    private fun render() {
        val on = name().isNotEmpty()
        bind.nameCta.isEnabled = on
        bind.nameCta.setBackgroundResource(if (on) R.drawable.bg_add_cta_on else R.drawable.bg_add_cta_off)
        bind.nameCta.setTextColor(
            if (on) UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorOnPrimary)
            else ColorUtils.setAlphaComponent(UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorOnSurface), 140),
        )
    }

    private fun confirm() {
        val name = name()
        if (name.isEmpty()) return
        callback?.onConfirm(name, bind.namePublic.isChecked)
        dismiss()
    }

    private fun fitSystemBars() {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(bind.root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()).bottom
            bind.nameTopBar.updateLayoutParams { height = top + (58 * density).toInt() }
            bind.nameTopBar.updatePadding(top = top)
            bind.nameContent.updatePadding(top = top + (78 * density).toInt())
            bind.nameCtaBar.updatePadding(bottom = bottom + (26 * density).toInt())
            insets
        }
        val surface = UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorSurface)
        bind.nameCtaBar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ColorUtils.setAlphaComponent(surface, 0), surface, surface),
        )
    }

    companion object {
        private const val TITLE = "title"
        private const val LABEL = "label"
        private const val HINT = "hint"
        private const val BUTTON = "button"
        private const val NAME = "name"
        private const val PUBLIC = "public"

        /** A new playlist's name, and whether it starts public. */
        @JvmStatic
        fun newPlaylist(manager: FragmentManager, callback: Callback) = show(manager, callback, bundleOf(
            TITLE to R.string.playlist_new_playlist, LABEL to R.string.ai_playlist_name_hint,
            HINT to R.string.add_to_playlist_new_name_hint, BUTTON to R.string.playlist_chooser_dialog_create_button, PUBLIC to true,
        ))

        /** A new folder's name, or a new name for the folder called [current]. */
        @JvmStatic
        fun folder(manager: FragmentManager, current: String?, callback: (String) -> Unit) = show(manager, { name, _ -> callback(name) }, bundleOf(
            TITLE to if (current == null) R.string.playlist_folder_create else R.string.playlist_folder_rename_title,
            LABEL to R.string.playlist_folder_name_hint, HINT to R.string.playlist_folder_name_example,
            BUTTON to if (current == null) R.string.playlist_chooser_dialog_create_button else R.string.playlist_edit_save,
            NAME to current,
        ))

        private fun show(manager: FragmentManager, callback: Callback, args: Bundle): NameDialog =
            NameDialog().apply {
                this.callback = callback
                arguments = args
                show(manager, TAG)
            }

        const val TAG = "name_dialog"
    }
}
