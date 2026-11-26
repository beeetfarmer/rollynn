package com.cappielloantonio.tempo.ui.menu

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.ToggleButton
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.BaseMediaService
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.dialog.PlaylistChooserDialog
import com.cappielloantonio.tempo.ui.fragment.PlayerControllerFragment
import com.cappielloantonio.tempo.ui.fragment.bottomsheetdialog.SongBottomSheetDialog
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The menus from below: the player's options sheet, its pickers, and a song's sheet. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class OptionsSheetsTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private val song = Child("s1").apply {
        title = "Neon Tides"; artist = "Halcyon Drive"; album = "Neon Tides"; suffix = "flac"; bitrate = 900; albumId = "al1"; artistId = "ar1"
    }

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
    }

    @After
    fun tearDown() {
        Preferences.setSleepTimerEnd(0)
        Preferences.setSleepTimerMinutes(0)
        Preferences.setPlaybackSpeed(1f)
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun settle() { idle(); AppTestEnv.settle(); idle() }

    private fun openPlayer(): PlayerControllerFragment {
        @Suppress("UNCHECKED_CAST")
        (ViewModelProvider(activity)[PlayerBottomSheetViewModel::class.java].liveMedia as MutableLiveData<Child>).value = song
        val player = PlayerControllerFragment()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, player).commitNow()
        idle()
        return player
    }

    private fun openOptions(player: PlayerControllerFragment): NowPlayingOptionsSheet {
        player.requireView().findViewById<View>(R.id.button_overflow_menu).performClick()
        settle()
        return player.childFragmentManager.findFragmentByTag("now_playing_options") as NowPlayingOptionsSheet
    }

    private fun Fragment.text(id: Int) = requireView().findViewById<TextView>(id).text.toString()

    private fun picker(sheet: NowPlayingOptionsSheet, key: String) = sheet.childFragmentManager.findFragmentByTag(key) as OptionPickerSheet

    private fun pick(picker: OptionPickerSheet, label: String) {
        val options = picker.requireView().findViewById<ViewGroup>(R.id.picker_options)
        (0 until options.childCount).map(options::getChildAt)
            .single { it.findViewById<TextView>(R.id.picker_row_label).text == label }.performClick()
        settle()
    }

    private fun checkedOption(picker: OptionPickerSheet): String {
        val options = picker.requireView().findViewById<ViewGroup>(R.id.picker_options)
        return (0 until options.childCount).map(options::getChildAt)
            .single { it.findViewById<View>(R.id.picker_row_check).visibility == View.VISIBLE }
            .findViewById<TextView>(R.id.picker_row_label).text.toString()
    }

    private fun lastSleepMinutes(): Int = shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents
        .last { it.action == BaseMediaService.ACTION_SET_SLEEP_TIMER }.getIntExtra(BaseMediaService.EXTRA_SLEEP_MINUTES, 99)

    @Test
    fun thePlayersMenuButtonOpensTheSheetForTheSongPlaying() {
        val sheet = openOptions(openPlayer())
        assertEquals("Neon Tides", sheet.text(R.id.np_title))
        assertEquals("Halcyon Drive · Neon Tides", sheet.text(R.id.np_subtitle))
        assertEquals("LOSSLESS", sheet.text(R.id.np_quality_badge))
        assertTrue(sheet.requireView().findViewById<View>(R.id.np_quality_badge).isShown)
        assertEquals("Off", sheet.text(R.id.np_sleep_value))
        assertEquals("1×", sheet.text(R.id.np_speed_value))
        assertEquals("Lossless", sheet.text(R.id.np_quality_value))
        assertEquals("Sleep timer, Off", sheet.requireView().findViewById<View>(R.id.np_sleep).contentDescription)
    }

    @Test
    fun theMenuButtonIsRoundWithADescription() {
        val button = openPlayer().requireView().findViewById<View>(R.id.button_overflow_menu)
        assertEquals("More options", button.contentDescription)
        assertEquals((36 * activity.resources.displayMetrics.density).toInt(), button.layoutParams.width)
    }

    @Test
    fun theSleepPickerTicksOffThenSetsTheTimer() {
        val sheet = openOptions(openPlayer())
        sheet.requireView().findViewById<View>(R.id.np_sleep).performClick()
        settle()
        val picker = picker(sheet, "sleep")
        assertEquals("Off", checkedOption(picker))
        pick(picker, "15 min")
        assertEquals(15, lastSleepMinutes())
    }

    @Test
    fun endOfSongIsOneOfTheChoices() {
        val sheet = openOptions(openPlayer())
        sheet.requireView().findViewById<View>(R.id.np_sleep).performClick()
        settle()
        pick(picker(sheet, "sleep"), "End of song")
        assertEquals(BaseMediaService.SLEEP_END_OF_SONG, lastSleepMinutes())
    }

    @Test
    fun aRunningTimerShowsItsMinutesAndTheMoon() {
        Preferences.setSleepTimerEnd(System.currentTimeMillis() + 23 * 60_000 - 1000)
        Preferences.setSleepTimerMinutes(25)
        val player = openPlayer()
        player.refreshSleepTimerBadge()
        assertTrue(player.requireView().findViewById<View>(R.id.sleep_timer_badge).isShown)
        val sheet = openOptions(player)
        assertEquals("23 min", sheet.text(R.id.np_sleep_value))

        sheet.requireView().findViewById<View>(R.id.np_sleep).performClick()
        settle()
        assertEquals("a running custom time is ticked as Custom", "Custom (25 min)", checkedOption(picker(sheet, "sleep")))
    }

    @Test
    fun noTimerNoMoon() {
        val player = openPlayer()
        player.refreshSleepTimerBadge()
        assertFalse(player.requireView().findViewById<View>(R.id.sleep_timer_badge).isShown)
    }

    @Test
    fun theSpeedPickerChangesTheSpeedAndTheButton() {
        val player = openPlayer()
        val sheet = openOptions(player)
        sheet.requireView().findViewById<View>(R.id.np_speed).performClick()
        settle()
        val picker = picker(sheet, "speed")
        assertEquals("1×", checkedOption(picker))
        pick(picker, "1.5×")
        assertEquals(1.5f, Preferences.getPlaybackSpeed())
        assertEquals("1.5×", sheet.text(R.id.np_speed_value))
        player.requireView().findViewById<Button>(R.id.player_playback_speed_button)?.let {
            assertEquals(activity.getString(R.string.player_playback_speed, 1.5f), it.text.toString())
        }
    }

    @Test
    fun likingFromTheSheetSaysSo() {
        val sheet = openOptions(openPlayer())
        val like = sheet.requireView().findViewById<ToggleButton>(R.id.np_like)
        assertFalse(like.isChecked)
        like.performClick()
        idle()
        assertTrue(like.isChecked)
        assertEquals("Unlike", like.contentDescription)
        val toast = sheet.requireView().rootView.findViewWithTag<ViewGroup>("top_toast")
        assertEquals("Added to Liked Songs", (toast.getChildAt(1) as TextView).text.toString())
    }

    @Test
    fun addToPlaylistOpensTheNewScreen() {
        val sheet = openOptions(openPlayer())
        sheet.requireView().findViewById<View>(R.id.np_add_to_playlist).performClick()
        settle()
        assertNotNull(activity.supportFragmentManager.fragments.filterIsInstance<PlaylistChooserDialog>().firstOrNull())
    }

    // A song's sheet (a row's ⋯)

    private fun openSongSheet(args: android.os.Bundle): SongBottomSheetDialog {
        activity.navController.navigate(R.id.songBottomSheetDialog, args)
        settle()
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return host.childFragmentManager.fragments.filterIsInstance<SongBottomSheetDialog>().single()
    }

    @Test
    fun aSongsSheetHasTheTilesAndNoRemoveOutsideAPlaylist() {
        val sheet = openSongSheet(bundleOf(Constants.TRACK_OBJECT to song))
        val view = sheet.requireView()
        assertEquals("Neon Tides", sheet.text(R.id.song_title_text_view))
        assertTrue(view.findViewById<View>(R.id.add_to_playlist_text_view).isShown)
        assertTrue(view.findViewById<View>(R.id.download_text_view).isShown)
        assertFalse(view.findViewById<View>(R.id.remove_text_view).isShown)
        val remove = view.findViewById<View>(R.id.remove_from_playlist_text_view)
        assertFalse("its card is hidden as well", (remove.parent as View).isShown)
        assertTrue(view.findViewById<View>(R.id.song_quality_badge).isShown)
    }

    @Test
    fun inAPlaylistTheSheetOffersRemove() {
        val sheet = openSongSheet(bundleOf(Constants.TRACK_OBJECT to song, Constants.PLAYLIST_ID to "p1", Constants.ITEM_POSITION to 2))
        val remove = sheet.requireView().findViewById<View>(R.id.remove_from_playlist_text_view)
        assertTrue(remove.isShown)
    }

    @Test
    fun likingFromASongsSheetSaysSo() {
        val sheet = openSongSheet(bundleOf(Constants.TRACK_OBJECT to song))
        sheet.requireView().findViewById<View>(R.id.button_favorite).performClick()
        idle()
        val toast = sheet.requireView().rootView.findViewWithTag<ViewGroup>("top_toast")
        assertEquals("Added to Liked Songs", (toast.getChildAt(1) as TextView).text.toString())
    }

    @Test
    fun aSongsSheetsAddToPlaylistOpensTheNewScreen() {
        val sheet = openSongSheet(bundleOf(Constants.TRACK_OBJECT to song))
        sheet.requireView().findViewById<View>(R.id.add_to_playlist_text_view).performClick()
        settle()
        assertNotNull(activity.supportFragmentManager.fragments.filterIsInstance<PlaylistChooserDialog>().firstOrNull())
    }
}
