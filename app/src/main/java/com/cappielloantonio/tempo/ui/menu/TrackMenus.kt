package com.cappielloantonio.tempo.ui.menu

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.dialog.PlaylistChooserDialog
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.DownloadUtil
import com.cappielloantonio.tempo.util.ExternalAudioReader
import com.cappielloantonio.tempo.util.ExternalAudioWriter
import com.cappielloantonio.tempo.util.MappingUtil
import com.cappielloantonio.tempo.util.MusicUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.SongBottomSheetViewModel
import java.lang.ref.WeakReference

/** What a song's menus share: which menu opens, and the actions both the quick menu and the sheet offer. */
@OptIn(UnstableApi::class)
object TrackMenus {
    /** In a menu bundle: open the full options sheet straight away (the row's ⋯), not the quick menu. */
    const val FULL = "TRACK_MENU_FULL"

    /** In a menu bundle: the album on screen, so the quick menu leaves out Go to Album. */
    const val ON_ALBUM = "TRACK_MENU_ON_ALBUM"

    /** Where the last touch went down (screen y, px): the quick menu lifts its card there. */
    @JvmField
    var lastTouchY = -1f

    /** A long-press opens the quick menu; a ⋯ (bundle marked [FULL]) the full sheet. */
    @JvmStatic
    fun open(fragment: Fragment, bundle: Bundle) {
        if (bundle.getBoolean(FULL)) showFull(fragment, bundle) else TrackQuickMenu.show(fragment, bundle)
    }

    @JvmStatic
    fun showFull(fragment: Fragment, bundle: Bundle) =
        NavHostFragment.findNavController(fragment).navigate(R.id.songBottomSheetDialog, bundle)

    /** Observes a lookup until its first answer. */
    private class FirstAnswer<T>(val lookup: LiveData<T>, val onAnswer: Observer<T>) : Observer<T> {
        fun drop() = lookup.removeObserver(this)

        override fun onChanged(value: T) {
            drop()
            onAnswer.onChanged(value)
        }
    }

    // Weak, so that a lookup whose screen is gone doesn't keep it; a live one is held by its owner.
    private var pageLookup: WeakReference<FirstAnswer<*>>? = null

    /**
     * Looks up a page to open and hands over the first answer only. A new lookup drops the one
     * before, whichever menu or player it came from, so only the latest tap counts.
     */
    @JvmStatic
    fun <T> lookUp(owner: LifecycleOwner, lookup: LiveData<T>, onAnswer: Observer<T>) {
        dropLookUp()
        val answer = FirstAnswer(lookup, onAnswer)
        pageLookup = WeakReference(answer)
        lookup.observe(owner, answer)
    }

    /** Drops the page lookup still loading, for a newer tap that opens something without one. */
    @JvmStatic
    fun dropLookUp() {
        pageLookup?.get()?.drop()
        pageLookup = null
    }

    /** Hides a sheet's row cards (tagged "options_card") whose rows are all hidden, and shows the rest. */
    @JvmStatic
    fun tidyCards(root: View) {
        if (root !is ViewGroup) return
        if (root.tag == "options_card") {
            root.isVisible = root.children.any { it.isVisible }
            return
        }
        root.children.forEach(::tidyCards)
    }

    /** "LOSSLESS" beside the title when what plays is the original lossless file; nothing otherwise. */
    @JvmStatic
    fun bindQualityBadge(badge: TextView, song: Child) {
        val context = badge.context
        val local = isDownloaded(context, song)
        val label = quality(context, song, MusicUtil.getTranscodingFormatPreference(), MusicUtil.getBitratePreference(), local)
        val lossless = label == context.getString(R.string.menu_quality_lossless)
        badge.isVisible = lossless
        badge.text = context.getString(R.string.menu_badge_lossless)
    }

    @JvmStatic
    fun isDownloaded(context: Context, song: Child): Boolean =
        if (Preferences.getDownloadDirectoryUri() == null) DownloadUtil.getDownloadTracker(context).isDownloaded(song.id)
        else ExternalAudioReader.getUri(song) != null

    @JvmStatic
    fun download(context: Context, song: Child) {
        if (Preferences.getDownloadDirectoryUri() == null) {
            DownloadUtil.getDownloadTracker(context).download(MappingUtil.mapDownload(song), Download(song))
        } else {
            ExternalAudioWriter.downloadToUserDirectory(context, song)
        }
    }

    @JvmStatic
    fun removeDownload(context: Context, song: Child) {
        if (Preferences.getDownloadDirectoryUri() == null) {
            DownloadUtil.getDownloadTracker(context).remove(MappingUtil.mapDownload(song), Download(song))
        } else {
            ExternalAudioReader.delete(song)
        }
    }

    @JvmStatic
    fun addToPlaylist(activity: FragmentActivity, songs: List<Child>) {
        PlaylistChooserDialog().apply {
            arguments = bundleOf(Constants.TRACKS_OBJECT to ArrayList(songs))
        }.show(activity.supportFragmentManager, null)
    }

    /**
     * Makes a share link on the server, copies it and offers the system share sheet; [done] gets
     * whether it worked.
     */
    @JvmStatic
    fun share(activity: Activity, owner: LifecycleOwner, viewModel: SongBottomSheetViewModel, done: (Boolean) -> Unit) {
        viewModel.shareTrack().observe(owner) { share ->
            val url = share?.url
            if (url == null) {
                TopToast.show(activity, activity.getString(R.string.share_unsupported_error))
                done(false)
                return@observe
            }
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(activity.getString(R.string.app_name), url))
            TopToast.show(activity, activity.getString(R.string.menu_link_copied))
            activity.startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null,
            ))
            done(true)
        }
    }

    /** "Artist · Album · 3:52", leaving out what's missing. */
    @JvmStatic
    fun details(song: Child, withDuration: Boolean): String = listOfNotNull(
        song.artist?.takeIf { it.isNotBlank() },
        song.album?.takeIf { it.isNotBlank() },
        song.duration?.takeIf { withDuration && it > 0 }?.let { MusicUtil.getReadableDurationString(it.toLong(), false) },
    ).joinToString(" · ")

    private val LOSSLESS = setOf("flac", "alac", "wav", "aif", "aiff", "ape", "wv", "dsf", "dff", "tta", "shn")

    @JvmStatic
    fun isLossless(suffix: String?) = suffix?.lowercase() in LOSSLESS

    /**
     * What the stream sounds like: "Lossless" when the original lossless file plays, "320 kbps"
     * when it's capped or lossy, "OPUS · 128 kbps" when transcoded. Null when nothing is known.
     * [format] and [maxBitrate] are the streaming settings in force ("raw" / "0" for the original).
     */
    @JvmStatic
    fun quality(context: Context, song: Child?, format: String?, maxBitrate: String?, local: Boolean): String? {
        val transcoded = !local && format != null && format != "raw"
        val cap = maxBitrate?.toIntOrNull()?.takeIf { it > 0 && !local }
        if (transcoded) {
            val name = format!!.uppercase()
            return if (cap != null) context.getString(R.string.menu_quality_transcoded, name, cap) else name
        }
        if (song == null) return null
        if (cap == null && isLossless(song.suffix)) return context.getString(R.string.menu_quality_lossless)
        val kbps = listOfNotNull(cap, song.bitrate?.takeIf { it > 0 }).minOrNull() ?: return song.suffix?.uppercase()
        return context.getString(R.string.menu_quality_kbps, kbps)
    }
}
