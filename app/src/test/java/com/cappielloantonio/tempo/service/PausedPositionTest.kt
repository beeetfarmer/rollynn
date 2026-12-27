package com.cappielloantonio.tempo.service

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.cappielloantonio.tempo.model.Queue
import com.cappielloantonio.tempo.repository.QueueRepository
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.AppTestEnv.db
import com.cappielloantonio.tempo.testutil.AppTestEnv.settle
import com.cappielloantonio.tempo.util.MappingUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The position the service saves for a paused song, which it comes back at after a restart. */
@RunWith(RobolectricTestRunner::class)
class PausedPositionTest {
    private lateinit var service: BaseMediaService
    private lateinit var player: ExoPlayer

    /** "a" was playing and is paused at 1:00. */
    @Before
    fun setUp() {
        AppTestEnv.install()
        db.queueDao().insertAll(
            listOf(Queue("a", trackOrder = 0, lastPlay = 500, playingChanged = 60_000), Queue("b", trackOrder = 1)),
        )
        service = Robolectric.buildService(BaseMediaService::class.java).get()
        // Set in onCreate, which is not run here; the player reports its audio session to it.
        BaseMediaService::class.java.getDeclaredField("equalizerManager").apply { isAccessible = true }
            .set(service, mock(EqualizerManager::class.java))
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setMediaItems(MappingUtil.mapMediaItems(listOf(Child("a"), Child("b"))), 0, 60_000)
        service.initializePlayerListener(player)
        settle()
    }

    @After
    fun tearDown() {
        player.release()
        AppTestEnv.uninstall()
    }

    private fun saved() = QueueRepository().let { it.lastPlayedMediaIndex to it.lastPlayedMediaTimestamp }
    private fun savedPositions() = db.queueDao().allSimple.sortedBy { it.trackOrder }.map { it.playingChanged }

    @Test
    fun aSeekWhilePausedIsSaved() {
        player.seekTo(180_000)
        settle()

        assertEquals(0 to 180_000L, saved())
    }

    @Test
    fun aSeekToAnotherSongWhilePausedIsSavedForThatSong() {
        player.seekTo(1, 30_000)
        settle()

        assertEquals(1 to 30_000L, saved())
        assertEquals("the song left keeps its own position", listOf(60_000L, 30_000L), savedPositions())
    }

    @Test
    fun theSavedSeekIsWhereARestartedPlayerResumes() {
        player.seekTo(180_000)
        settle()

        val restarted = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        service.restorePlayerFromQueue(restarted)
        assertEquals("a", restarted.currentMediaItem!!.mediaId)
        assertEquals(180_000L, restarted.currentPosition)
        restarted.release()
    }

    @Test
    fun pausingStillSavesThePosition() {
        val playing = mock(Player::class.java)
        service.initializePlayerListener(playing)
        val listener = ArgumentCaptor.forClass(Player.Listener::class.java)
        verify(playing).addListener(listener.capture())
        `when`(playing.currentMediaItem).thenReturn(player.currentMediaItem)
        `when`(playing.currentPosition).thenReturn(90_000)

        listener.value.onIsPlayingChanged(false)
        settle()

        assertEquals(0 to 90_000L, saved())
    }
}
