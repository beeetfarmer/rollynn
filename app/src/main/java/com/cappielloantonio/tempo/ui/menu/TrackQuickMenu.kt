package com.cappielloantonio.tempo.ui.menu

import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.databinding.DialogTrackQuickMenuBinding
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.util.UIUtil
import com.cappielloantonio.tempo.viewmodel.SongBottomSheetViewModel

/**
 * Long-press on a song: the screen blurs and dims, the row lifts as a card with a Play button,
 * and the quick actions float underneath (above, when there's no room). "All Options…" opens the
 * full sheet with the same arguments.
 */
@OptIn(UnstableApi::class)
class TrackQuickMenu : DialogFragment() {
    private var _bind: DialogTrackQuickMenuBinding? = null
    private val bind get() = _bind!!
    private lateinit var viewModel: SongBottomSheetViewModel
    private lateinit var song: Child

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        Dialog(requireContext(), R.style.QuickMenuDialog).apply {
            window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && w.windowManager.isCrossWindowBlurEnabled) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    w.attributes = w.attributes.apply { blurBehindRadius = (14 * resources.displayMetrics.density).toInt() }
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _bind = DialogTrackQuickMenuBinding.inflate(inflater, container, false)
        return bind.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        song = requireArguments().getParcelable(Constants.TRACK_OBJECT) ?: run { dismiss(); return }
        viewModel = ViewModelProvider(this)[SongBottomSheetViewModel::class.java]
        viewModel.song = song

        bind.quickScrim.setOnClickListener { dismiss() }
        CustomGlideRequest.Builder.from(requireContext(), song.coverArtId, CustomGlideRequest.ResourceType.Song).build().into(bind.quickCover)
        bind.quickTitle.text = song.title
        bind.quickExplicit.isVisible = song.isExplicit
        bind.quickSubtitle.text = TrackMenus.details(song, withDuration = true)
        bind.quickPlay.contentDescription = getString(R.string.menu_play_song, song.title)
        bind.quickPlay.setOnClickListener {
            mainActivity()?.let { MediaManager.startQueue(it.mediaBrowserListenableFuture, song); it.setBottomSheetInPeek(true) }
            dismiss()
        }
        ViewCompat.setAccessibilityPaneTitle(bind.quickPanel, getString(R.string.menu_quick_actions_for, song.title))
        buildRows()

        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        view.post { if (_bind != null) placeAndAnimate() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _bind = null
    }

    private fun mainActivity() = activity as? MainActivity

    private fun buildRows() {
        val panel = bind.quickPanel
        panel.removeAllViews()
        val args = requireArguments()

        row(R.string.song_bottom_sheet_play_next, R.drawable.ic_menu_play_next) {
            mainActivity()?.let { MediaManager.enqueue(it.mediaBrowserListenableFuture, song, true); it.setBottomSheetInPeek(true) }
            done(R.string.menu_toast_playing_next)
        }
        row(R.string.song_bottom_sheet_add_to_queue, R.drawable.ic_menu_play_last) {
            mainActivity()?.let { MediaManager.enqueue(it.mediaBrowserListenableFuture, song, false); it.setBottomSheetInPeek(true) }
            done(R.string.menu_toast_added_to_queue)
        }
        row(R.string.song_bottom_sheet_add_to_playlist, R.drawable.ic_menu_playlist_add) {
            TrackMenus.addToPlaylist(requireActivity(), listOf(song))
            dismiss()
        }
        val liked = song.starred != null
        row(if (liked) R.string.menu_unlike else R.string.menu_like,
            if (liked) R.drawable.ic_menu_heart_filled else R.drawable.ic_menu_heart, accentIcon = liked) {
            viewModel.setFavorite(requireContext())
            keepOpen(if (liked) R.string.menu_toast_unliked else R.string.menu_toast_liked)
        }
        val downloaded = TrackMenus.isDownloaded(requireContext(), song)
        row(if (downloaded) R.string.song_bottom_sheet_remove else R.string.song_bottom_sheet_download,
            R.drawable.ic_menu_download, accentIcon = downloaded) {
            if (downloaded) TrackMenus.removeDownload(requireContext(), song) else TrackMenus.download(requireContext(), song)
            keepOpen(if (downloaded) R.string.menu_toast_download_removed else R.string.menu_toast_downloading)
        }
        if (Preferences.isSharingEnabled()) {
            row(R.string.song_bottom_sheet_share, R.drawable.ic_menu_share) {
                TrackMenus.share(requireActivity(), requireActivity(), viewModel) { }
                dismiss()
            }
        }
        if (song.albumId != null && song.albumId != args.getString(TrackMenus.ON_ALBUM)) {
            row(R.string.song_bottom_sheet_go_to_album, R.drawable.ic_menu_album) {
                val nav = NavHostFragment.findNavController(this)
                val activity = requireActivity() // this menu is gone by the time the answer comes
                TrackMenus.lookUp(activity, viewModel.album) { album ->
                    if (album != null) nav.navigate(R.id.albumPageFragment, bundleOf(Constants.ALBUM_OBJECT to album))
                    else TopToast.show(activity, activity.getString(R.string.song_bottom_sheet_error_retrieving_album))
                }
                dismiss()
            }
        }
        panel.addView(View(requireContext()).apply { setBackgroundColor(0x40000000) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (6 * resources.displayMetrics.density).toInt()))
        row(R.string.menu_all_options, R.drawable.ic_menu_more, strong = true) {
            val nav = NavHostFragment.findNavController(this)
            val full = Bundle(args).apply { remove(TrackMenus.FULL) }
            dismiss()
            nav.navigate(R.id.songBottomSheetDialog, full)
        }
    }

    private fun row(label: Int, @DrawableRes icon: Int, accentIcon: Boolean = false, strong: Boolean = false, onClick: () -> Unit) {
        val panel = bind.quickPanel
        val view = LayoutInflater.from(panel.context).inflate(R.layout.item_quick_menu_row, panel, false)
        val accent = UIUtil.getThemeColor(panel.context, androidx.appcompat.R.attr.colorPrimary)
        view.findViewById<TextView>(R.id.quick_row_label).apply {
            setText(label)
            if (strong) {
                setTextColor(accent)
                typeface = ResourcesCompat.getFont(context, R.font.inter_bold)
            }
        }
        view.findViewById<ImageView>(R.id.quick_row_icon).apply {
            setImageResource(icon)
            if (accentIcon || strong) setColorFilter(accent)
        }
        view.contentDescription = getString(label)
        view.setOnClickListener { onClick() }
        panel.addView(view)
    }

    private fun done(message: Int) {
        TopToast.show(requireActivity(), getString(message))
        dismiss()
    }

    /** Like and Download stay a moment so the change shows, then close. */
    private fun keepOpen(message: Int) {
        TopToast.show(requireActivity(), getString(message))
        buildRows()
        bind.root.postDelayed({ if (isAdded) dismissAllowingStateLoss() }, KEEP_OPEN_MS)
    }

    private fun placeAndAnimate() {
        val root = bind.root
        val insets = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val gap = 8 * resources.displayMetrics.density
        val touch = TrackMenus.lastTouchY.takeIf { it >= 0 } ?: (root.height * 0.35f)
        val (cardTop, panelTop) = place(
            touch, bind.quickCard.height.toFloat(), bind.quickPanel.height.toFloat(),
            (insets?.top ?: 0) + gap, root.height - (insets?.bottom ?: 0) - gap, gap,
        )
        bind.quickCard.translationY = cardTop
        bind.quickPanel.translationY = panelTop
        val below = panelTop > cardTop

        bind.quickCard.apply {
            scaleX = 0.96f; scaleY = 0.96f; alpha = 0.7f
            animate().scaleX(LIFT).scaleY(LIFT).alpha(1f).setDuration(280).start()
        }
        bind.quickPanel.apply {
            pivotX = 0f
            pivotY = if (below) 0f else height.toFloat()
            scaleX = 0.85f; scaleY = 0.85f; alpha = 0f
            animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280).start()
        }
    }

    companion object {
        const val KEEP_OPEN_MS = 600L
        private const val LIFT = 1.03f
        private const val TAG = "track_quick_menu"

        @JvmStatic
        fun show(host: Fragment, args: Bundle) {
            if (host.childFragmentManager.findFragmentByTag(TAG) != null) return
            TrackQuickMenu().apply { arguments = args }.show(host.childFragmentManager, TAG)
        }

        /**
         * Where the card and the panel go: the card centred on the touch, the panel [gap] below
         * it, or above when it doesn't fit below; both kept within [top]..[bottom].
         */
        @JvmStatic
        fun place(touchY: Float, cardH: Float, panelH: Float, top: Float, bottom: Float, gap: Float): Pair<Float, Float> {
            var card = (touchY - cardH / 2).coerceIn(top, maxOf(top, bottom - cardH))
            if (card + cardH + gap + panelH <= bottom) return card to card + cardH + gap
            if (card - gap - panelH >= top) return card to card - gap - panelH
            // Neither fits as is: slide the card up until the panel fits below it.
            card = maxOf(top, bottom - panelH - gap - cardH)
            return card to card + cardH + gap
        }
    }
}
