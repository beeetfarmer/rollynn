package com.cappielloantonio.tempo.ui.dialog

import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.DialogAddToPlaylistBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.AddRecentAdapter
import com.cappielloantonio.tempo.ui.adapter.AddToPlaylistAdapter
import com.cappielloantonio.tempo.ui.menu.TopToast
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistAdder
import com.cappielloantonio.tempo.util.PlaylistLibrary
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.viewmodel.AddToPlaylistViewModel
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel
import com.google.android.material.R as MaterialR

/**
 * Add to Playlist, full screen (Design/AddToPlaylist): what's being added, a find field, an inline
 * New Playlist, the recently used covers, every playlist the user can change in its folders, and
 * one button that adds to all the ticked ones. Takes the songs as [Constants.TRACKS_OBJECT].
 */
class PlaylistChooserDialog : DialogFragment() {
    private var _bind: DialogAddToPlaylistBinding? = null
    private val bind get() = _bind!!
    private lateinit var viewModel: AddToPlaylistViewModel
    private lateinit var libraryModel: PlaylistLibraryViewModel
    private var library: PlaylistLibrary? = null
    private val list = AddToPlaylistAdapter(onItem = { toggle(it.key) }, onFolder = { viewModel.toggleFolder(it.folder.id) })
    private val recents = AddRecentAdapter { toggle(it.key) }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        Dialog(requireContext(), R.style.AddToPlaylistDialog).apply {
            window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }
        }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _bind = DialogAddToPlaylistBinding.inflate(inflater, container, false)
        return bind.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel = ViewModelProvider(this)[AddToPlaylistViewModel::class.java]
        libraryModel = ViewModelProvider(this)[PlaylistLibraryViewModel::class.java]
        @Suppress("DEPRECATION")
        val songs = requireArguments().getParcelableArrayList<Child>(Constants.TRACKS_OBJECT).orEmpty()
        viewModel.start(songs)

        fitSystemBars()
        bindSongs(songs)
        bind.addCancel.setOnClickListener { dismiss() }
        bind.addList.adapter = list
        bind.addList.itemAnimator = null
        bind.addRecent.adapter = recents
        bind.addFind.setText(viewModel.query)
        bind.addFind.doAfterTextChanged { viewModel.query = it?.toString().orEmpty() }
        bind.addPublic.isChecked = viewModel.isPublic
        bind.addPublic.setOnCheckedChangeListener { _, on -> viewModel.isPublic = on }
        bind.addNewRow.setOnClickListener { viewModel.creating = true }
        bind.addNewCancel.setOnClickListener {
            bind.addNewName.text = null
            viewModel.creating = false
        }
        bind.addNewCreate.setOnClickListener { createPlaylist() }
        bind.addNewName.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_DONE).also { if (it) createPlaylist() }
        }
        bind.addCta.setOnClickListener { submit() }

        libraryModel.library.observe(viewLifecycleOwner) {
            library = it
            viewModel.lookUpContents(it)
            render()
        }
        libraryModel.refresh()
        viewModel.changed.observe(viewLifecycleOwner) { render() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _bind = null
    }

    /** The bar keeps clear of the status bar, the button of the navigation bar and keyboard. */
    private fun fitSystemBars() {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(bind.root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()).bottom
            bind.addTopBar.updateLayoutParams { height = top + (58 * density).toInt() }
            bind.addTopBar.updatePadding(top = top)
            bind.addScroll.updatePadding(top = top + (72 * density).toInt(), bottom = bottom + (120 * density).toInt())
            bind.addCtaBar.updatePadding(bottom = bottom + (26 * density).toInt())
            insets
        }
        val surface = UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorSurface)
        bind.addCtaBar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ColorUtils.setAlphaComponent(surface, 0), surface, surface),
        )
    }

    private fun bindSongs(songs: List<Child>) {
        val first = songs.firstOrNull()
        bind.addSongOverline.text = resources.getQuantityString(R.plurals.add_to_playlist_adding, songs.size, songs.size)
        CustomGlideRequest.Builder.from(requireContext(), first?.coverArtId, CustomGlideRequest.ResourceType.Song).build().into(bind.addSongCover)
        val albums = songs.mapNotNull { it.album }.distinct()
        val artists = songs.mapNotNull { it.artist }.distinct()
        bind.addSongTitle.text = when {
            songs.size == 1 -> first?.title
            albums.size == 1 -> albums[0]
            else -> resources.getQuantityString(R.plurals.add_to_playlist_song_count, songs.size, songs.size)
        }
        bind.addSongArtist.text = when (artists.size) {
            0 -> ""
            1 -> artists[0]
            else -> getString(R.string.add_to_playlist_various_artists)
        }
    }

    private fun toggle(key: String) {
        library?.let { viewModel.toggle(it, key) }
    }

    private fun createPlaylist() {
        viewModel.create(bind.addNewName.text?.toString().orEmpty(), getString(R.string.add_to_playlist_new))
        bind.addNewName.text = null
        hideKeyboard()
    }

    private fun render() {
        val bind = _bind ?: return
        val library = library ?: return
        val model = viewModel.model(library)
        val offline = NetworkUtil.isServerUnreachable()

        bind.addNewRow.isVisible = !viewModel.creating
        bind.addNewEditor.isVisible = viewModel.creating
        if (viewModel.creating && !bind.addNewName.hasFocus()) {
            bind.addNewName.requestFocus()
            bind.addNewName.post { requireContext().getSystemService<InputMethodManager>()?.showSoftInput(bind.addNewName, 0) }
        }

        val recent = model.recents()
        bind.addRecentLabel.isVisible = recent.isNotEmpty()
        bind.addRecent.isVisible = recent.isNotEmpty()
        recents.submitList(recent)

        val rows = model.rows()
        bind.addListLabel.setText(if (model.searching) R.string.add_to_playlist_results else R.string.add_to_playlist_all)
        bind.addListLabel.isVisible = rows.isNotEmpty()
        list.submitList(rows)
        bind.addEmpty.isVisible = rows.isEmpty() || offline
        bind.addEmpty.setText(when {
            offline -> R.string.add_to_playlist_offline
            model.searching -> R.string.add_to_playlist_no_match
            else -> R.string.playlist_chooser_dialog_empty
        })

        val count = viewModel.selectedCount
        val on = count > 0 && !offline
        bind.addCta.isEnabled = on
        bind.addCta.setBackgroundResource(if (on) R.drawable.bg_add_cta_on else R.drawable.bg_add_cta_off)
        bind.addCta.setTextColor(
            if (on) UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorOnPrimary)
            else ColorUtils.setAlphaComponent(UIUtil.getThemeColor(requireContext(), MaterialR.attr.colorOnSurface), 140),
        )
        bind.addCta.elevation = if (on) 10 * resources.displayMetrics.density else 0f
        bind.addCta.text = if (count == 0) getString(R.string.add_to_playlist_select)
        else resources.getQuantityString(R.plurals.add_to_playlist_add_to, count, count)
    }

    private fun submit() {
        val library = library ?: return
        val activity = requireActivity()
        val songs = viewModel.songs
        viewModel.submit(library) { outcome ->
            val message = PlaylistAdder.message(activity, outcome, songs)
            if (message.isEmpty()) return@submit
            if (outcome.added.isEmpty()) {
                TopToast.show(activity, message)
                return@submit
            }
            TopToast.show(activity, message, activity.getString(R.string.add_to_playlist_undo), Runnable {
                PlaylistAdder.undo(outcome) { ok ->
                    TopToast.show(activity, activity.getString(if (ok) R.string.add_to_playlist_undone else R.string.add_to_playlist_undo_failed))
                }
            })
        }
        dismiss()
    }

    private fun hideKeyboard() {
        requireContext().getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(bind.root.windowToken, 0)
    }
}
