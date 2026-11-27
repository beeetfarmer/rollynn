package com.cappielloantonio.tempo.ui.fragment

import android.content.res.Configuration
import android.view.View
import androidx.annotation.OptIn
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.findNavController
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.viewmodel.PlaylistLibraryViewModel

/**
 * Pages whose cover-coloured header runs under the status bar: a playlist folder, a playlist and
 * Liked Songs. Call [enter] from onResume and [leave] from onPause, as the album page does.
 */
@OptIn(UnstableApi::class)
object ImmersivePage {
    fun enter(fragment: Fragment) {
        val activity = fragment.activity as? MainActivity ?: return
        activity.applyImmersiveSystemBars()
        val dark = (fragment.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).isAppearanceLightStatusBars = !dark
    }

    fun leave(fragment: Fragment) {
        (fragment.activity as? MainActivity)?.restoreDefaultSystemBars()
    }

    /** Keeps [view]'s own top padding below the status bar, which the page now draws under. */
    fun padBelowStatusBar(view: View) {
        val top = view.paddingTop
        val apply = { insets: WindowInsetsCompat? ->
            insets?.let { view.updatePadding(top = top + it.getInsets(WindowInsetsCompat.Type.statusBars()).top) }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets -> apply(insets); insets }
        // A header inside a list attaches after the window handed out its insets, and again
        // each time it scrolls back into view, so it reads them itself rather than wait.
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = apply(ViewCompat.getRootWindowInsets(v)).let {}
            override fun onViewDetachedFromWindow(v: View) {}
        })
        apply(ViewCompat.getRootWindowInsets(view))
    }

    /** Where the back link goes: the Playlists tab, the folder the page was opened from, or just "Back". */
    fun backLabel(fragment: Fragment): String {
        val previous = fragment.findNavController().previousBackStackEntry ?: return fragment.getString(R.string.page_back)
        return when (previous.destination.id) {
            R.id.playlistCatalogueFragment -> fragment.getString(R.string.tab_title_playlists)
            R.id.homeFragment -> fragment.getString(R.string.home_title)
            R.id.libraryFragment -> fragment.getString(R.string.tab_title_library)
            R.id.playlistFolderFragment -> {
                val library: PlaylistLibraryViewModel by fragment.activityViewModels()
                val id = previous.arguments?.getLong(Constants.PLAYLIST_FOLDER_ID)
                id?.let { library.library.value?.folder(it)?.name } ?: fragment.getString(R.string.page_back)
            }
            else -> fragment.getString(R.string.page_back)
        }
    }
}
