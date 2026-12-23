package com.cappielloantonio.tempo.ui.menu

import android.content.Context
import android.media.MediaRouter2
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ToggleButton
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.service.BaseMediaService
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.fragment.PlayerControllerFragment
import com.cappielloantonio.tempo.util.MusicUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import com.cappielloantonio.tempo.viewmodel.SongBottomSheetViewModel
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The player's ⋯ (and a long-press on the artwork): the song playing, a like button, three quick
 * tiles and the rows from Design/MenuNowPlaying. Shown from [PlayerControllerFragment]'s child
 * fragments, which does the work.
 */
@OptIn(UnstableApi::class)
class NowPlayingOptionsSheet : BottomSheetDialogFragment(), OptionPickerSheet.Listener {
    private val host get() = parentFragment as? PlayerControllerFragment
    private lateinit var player: PlayerBottomSheetViewModel
    private lateinit var songs: SongBottomSheetViewModel
    private var media: Child? = null
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            view?.let(::bindValues)
            ticker.postDelayed(this, 30_000)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.bottom_sheet_now_playing, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        player = ViewModelProvider(requireActivity())[PlayerBottomSheetViewModel::class.java]
        songs = ViewModelProvider(this)[SongBottomSheetViewModel::class.java]
        player.liveMedia.observe(viewLifecycleOwner) { m ->
            if (m == null) { dismissAllowingStateLoss(); return@observe }
            media = m
            songs.song = m
            bindSong(view, m)
            bindValues(view)
        }

        view.click(R.id.np_add_to_playlist) { host?.launchPlaylistChooser() }
        view.findViewById<View>(R.id.np_download).setOnClickListener {
            val m = media ?: return@setOnClickListener
            if (TrackMenus.isDownloaded(requireContext(), m)) {
                TrackMenus.removeDownload(requireContext(), m)
                TopToast.show(requireActivity(), getString(R.string.menu_toast_download_removed))
            } else {
                TrackMenus.download(requireContext(), m)
                TopToast.show(requireActivity(), getString(R.string.menu_toast_downloading))
            }
            dismiss()
        }
        view.findViewById<View>(R.id.np_share).apply {
            isVisible = Preferences.isSharingEnabled()
            setOnClickListener { TrackMenus.share(requireActivity(), requireActivity(), songs) { }; dismiss() }
        }
        view.click(R.id.np_go_album) { host?.goToAlbum() }
        view.click(R.id.np_go_artist) { host?.goToArtist() }
        view.click(R.id.np_track_info) { host?.showTrackInfo() }
        view.findViewById<View>(R.id.np_sleep).setOnClickListener { pickSleep() }
        view.findViewById<View>(R.id.np_speed).setOnClickListener { pickSpeed() }
        view.click(R.id.np_equaliser) { host?.openEqualizer() }
        view.click(R.id.np_quality) {
            NavHostFragment.findNavController(requireParentFragment()).navigate(R.id.settingsFragment)
            (activity as? MainActivity)?.collapseBottomSheetDelayed()
        }
        view.click(R.id.np_radio) { host?.startInstantMix() }
        view.findViewById<View>(R.id.np_output).apply {
            isVisible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    MediaRouter2.getInstance(requireContext()).showSystemOutputSwitcher()
                }
                dismiss()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ticker.post(tick)
    }

    override fun onPause() {
        super.onPause()
        ticker.removeCallbacks(tick)
    }

    private fun View.click(id: Int, action: () -> Unit) =
        findViewById<View>(id).setOnClickListener { action(); dismiss() }

    private fun bindSong(view: View, m: Child) {
        CustomGlideRequest.Builder.from(requireContext(), m.coverArtId, CustomGlideRequest.ResourceType.Song)
            .build().into(view.findViewById(R.id.np_cover))
        view.findViewById<TextView>(R.id.np_title).text = m.title
        view.findViewById<TextView>(R.id.np_subtitle).text = TrackMenus.details(m, withDuration = false)
        TrackMenus.bindQualityBadge(view.findViewById(R.id.np_quality_badge), m)
        view.findViewById<ToggleButton>(R.id.np_like).apply {
            isChecked = m.starred != null
            contentDescription = getString(if (isChecked) R.string.menu_unlike else R.string.menu_like)
            setOnClickListener {
                player.setFavorite(requireContext(), m)
                val liked = m.starred != null
                isChecked = liked
                contentDescription = getString(if (liked) R.string.menu_unlike else R.string.menu_like)
                TopToast.show(view, getString(if (liked) R.string.menu_toast_liked else R.string.menu_toast_unliked))
            }
        }
        val downloaded = TrackMenus.isDownloaded(requireContext(), m)
        view.findViewById<TextView>(R.id.np_download).apply {
            setText(if (downloaded) R.string.menu_remove_download else R.string.song_bottom_sheet_download)
            compoundDrawablesRelative[1]?.mutate()?.setTint(
                if (downloaded) com.cappielloantonio.tempo.util.UIUtil.getThemeColor(context, androidx.appcompat.R.attr.colorPrimary)
                else currentTextColor,
            )
        }
    }

    private fun bindValues(view: View) {
        val context = view.context
        value(view, R.id.np_sleep, R.id.np_sleep_label, R.id.np_sleep_value, sleepLabel(context, Preferences.getSleepTimerEnd(), Preferences.getSleepTimerMinutes(), System.currentTimeMillis()))
        value(view, R.id.np_speed, R.id.np_speed_label, R.id.np_speed_value, speedLabel(Preferences.getPlaybackSpeed()))
        val m = media
        val quality = TrackMenus.quality(
            context, m, MusicUtil.getTranscodingFormatPreference(), MusicUtil.getBitratePreference(),
            m != null && TrackMenus.isDownloaded(context, m),
        )
        value(view, R.id.np_quality, R.id.np_quality_label, R.id.np_quality_value, quality ?: "")
        host?.refreshSleepTimerBadge()
    }

    /** The value on the right of a row; the row reads "Sleep timer, 15 min" to TalkBack. */
    private fun value(view: View, rowId: Int, labelId: Int, valueId: Int, text: String) {
        val label = view.findViewById<TextView>(labelId).text
        view.findViewById<TextView>(valueId).text = text
        view.findViewById<View>(rowId).contentDescription = if (text.isEmpty()) label else "$label, $text"
    }

    private fun pickSleep() {
        val end = Preferences.getSleepTimerEnd()
        val minutes = Preferences.getSleepTimerMinutes()
        val active = end > System.currentTimeMillis()
        val customActive = active && minutes > 0 && minutes !in SLEEP_PRESETS
        val labels = arrayListOf(getString(R.string.sleep_timer_off))
        SLEEP_PRESETS.drop(1).forEach {
            labels += if (it == 60) getString(R.string.menu_sleep_one_hour) else getString(R.string.menu_minutes_short, it)
        }
        labels += getString(R.string.menu_sleep_end_of_song)
        labels += if (customActive) getString(R.string.sleep_timer_custom_active, minutes) else getString(R.string.sleep_timer_custom)
        val checked = when {
            !active -> 0
            minutes == BaseMediaService.SLEEP_END_OF_SONG -> SLEEP_PRESETS.size
            customActive -> SLEEP_PRESETS.size + 1
            else -> SLEEP_PRESETS.indexOf(minutes)
        }
        OptionPickerSheet.show(this, PICK_SLEEP, getString(R.string.sleep_timer_title), labels, checked)
    }

    private fun pickSpeed() {
        val current = Preferences.getPlaybackSpeed()
        OptionPickerSheet.show(
            this, PICK_SPEED, getString(R.string.playback_speed_dialog_title),
            ArrayList(SPEEDS.map(::speedLabel)), SPEEDS.indexOfFirst { abs(it - current) < 0.01f },
        )
    }

    override fun onOptionPicked(requestKey: String, index: Int, id: String?) {
        val host = host ?: return
        when (requestKey) {
            PICK_SLEEP -> when (index) {
                in SLEEP_PRESETS.indices -> host.setSleepTimer(SLEEP_PRESETS[index])
                SLEEP_PRESETS.size -> host.setSleepTimer(BaseMediaService.SLEEP_END_OF_SONG)
                else -> host.showCustomSleepTimerInput()
            }
            PICK_SPEED -> SPEEDS.getOrNull(index)?.let(host::applyPlaybackSpeed)
        }
        // The service records the timer as it gets the broadcast; show it once it has.
        ticker.postDelayed({ view?.let(::bindValues) }, 300)
        view?.let(::bindValues)
    }

    companion object {
        private const val PICK_SLEEP = "sleep"
        private const val PICK_SPEED = "speed"
        val SLEEP_PRESETS = listOf(0, 15, 30, 45, 60)
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

        /** "Off", "End of song" or the minutes left ("23 min"). */
        @JvmStatic
        fun sleepLabel(context: Context, end: Long, minutes: Int, now: Long): String = when {
            end <= now -> context.getString(R.string.sleep_timer_off)
            minutes == BaseMediaService.SLEEP_END_OF_SONG -> context.getString(R.string.menu_sleep_end_of_song)
            else -> context.getString(R.string.menu_minutes_short, ceil((end - now) / 60_000.0).toInt())
        }

        /** "1×", "1.25×". */
        @JvmStatic
        fun speedLabel(speed: Float): String =
            (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')) + "×"
    }
}
