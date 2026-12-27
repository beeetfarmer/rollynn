package com.cappielloantonio.tempo.service

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.SessionMediaItem
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.util.MappingUtil
import com.cappielloantonio.tempo.widget.WidgetProvider4x1
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The link the home screen widget opens when its album is tapped. */
@RunWith(RobolectricTestRunner::class)
class WidgetAlbumLinkTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        AppTestEnv.install()
        // A new widget asks the running service what is playing; here only the listener tells it.
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        player = ExoPlayer.Builder(app).build()
    }

    @After
    fun tearDown() {
        player.release()
        AppTestEnv.uninstall()
    }

    private fun linkOnWidget(item: MediaItem): String? {
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val id = widgets.createWidget(WidgetProvider4x1::class.java, R.layout.widget_layout_large)
        AppWidgetManager.getInstance(app).updateAppWidgetOptions(
            id, Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 1000) },
        )
        val service = Robolectric.buildService(BaseMediaService::class.java).get()
        // Set in onCreate, which is not run here.
        BaseMediaService::class.java.getDeclaredField("equalizerManager").apply { isAccessible = true }
            .set(service, mock(EqualizerManager::class.java))
        service.initializePlayerListener(player)
        player.setMediaItem(item)
        AppTestEnv.settle()

        widgets.getViewFor(id).findViewById<View>(R.id.album).performClick()
        return shadowOf(app).nextStartedActivity.dataString
    }

    private val song = Child("s1", title = "One", album = "Album", albumId = "al1")

    @Test
    fun itNamesThePlayingSong() =
        assertEquals("tempo://asset/album/al1?song=s1", linkOnWidget(MappingUtil.mapMediaItem(song)))

    @Test
    fun itNamesASongStartedFromAndroidAuto() =
        assertEquals("tempo://asset/album/al1?song=s1", linkOnWidget(SessionMediaItem(song).getMediaItem()))
}
