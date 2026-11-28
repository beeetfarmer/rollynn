package com.cappielloantonio.tempo.ui.activity

import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.util.Constants
import androidx.media3.ui.PlayerView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** The title and artist in the lower left of a playing video, which come and go with the controls. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class MusicVideoInfoOverlayTest {
    private lateinit var controller: ActivityController<MusicVideoPlayerActivity>

    @Before
    fun setUp() = AppTestEnv.install()

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun start(video: PopinnVideo): MusicVideoPlayerActivity {
        val intent = Intent(RuntimeEnvironment.getApplication(), MusicVideoPlayerActivity::class.java).putExtra(Constants.MUSIC_VIDEO_OBJECT, video)
        controller = Robolectric.buildActivity(MusicVideoPlayerActivity::class.java, intent).setup()
        idle()
        return controller.get()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun MusicVideoPlayerActivity.info() = findViewById<View>(R.id.music_video_info)
    private fun MusicVideoPlayerActivity.player() = findViewById<PlayerView>(R.id.music_video_player_view)

    @Test
    fun itNamesTheVideoAndItsArtist() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides", artistName = "Mira Vale"))
        assertEquals("Neon Tides", a.findViewById<TextView>(R.id.music_video_info_title).text.toString())
        assertEquals("Mira Vale", a.findViewById<TextView>(R.id.music_video_info_artist).text.toString())
        val params = a.info().layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals("lower left", android.view.Gravity.START or android.view.Gravity.BOTTOM, params.gravity)
    }

    @Test
    fun noArtistLeavesOnlyTheTitle() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides"))
        assertEquals(View.GONE, a.findViewById<View>(R.id.music_video_info_artist).visibility)
    }

    @Test
    fun itShowsWithTheControlsAndHidesWithThem() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides", artistName = "Mira Vale"))
        a.player().hideController()
        idle()
        assertFalse(a.info().isShown)
        a.player().showController()
        idle()
        assertTrue(a.info().isShown)
        assertEquals(1f, a.info().alpha, 0.01f)
        a.player().hideController()
        idle()
        assertEquals(View.GONE, a.info().visibility)
    }

    @Test
    fun itDoesNotTakeTaps() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides"))
        assertFalse(a.info().isClickable)
    }

    // Landscape first, with a button for portrait

    private fun MusicVideoPlayerActivity.rotate() = findViewById<android.widget.ImageButton>(R.id.music_video_rotate)

    @Test
    fun videosOpenInLandscape() {
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getActivityInfo(android.content.ComponentName(app, MusicVideoPlayerActivity::class.java), 0)
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, info.screenOrientation)
    }

    @Test
    fun theRotateButtonSwitchesToPortraitAndBack() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides"))
        assertEquals("Rotate to portrait", a.rotate().contentDescription)

        a.rotate().performClick()
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, a.requestedOrientation)
        assertEquals("Rotate to landscape", a.rotate().contentDescription)

        a.rotate().performClick()
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, a.requestedOrientation)
        assertEquals("Rotate to portrait", a.rotate().contentDescription)
    }

    @Test
    fun theRotateButtonComesAndGoesWithTheControls() {
        val a = start(PopinnVideo(id = "v1", title = "Neon Tides"))
        a.player().hideController()
        idle()
        assertEquals(View.GONE, a.rotate().visibility)
        a.player().showController()
        idle()
        assertTrue(a.rotate().isShown)
        assertEquals(1f, a.rotate().alpha, 0.01f)
        a.player().hideController()
        idle()
        assertEquals(View.GONE, a.rotate().visibility)
    }
}
