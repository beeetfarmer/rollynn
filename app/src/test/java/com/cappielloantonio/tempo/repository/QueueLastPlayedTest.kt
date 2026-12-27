package com.cappielloantonio.tempo.repository

import com.cappielloantonio.tempo.model.Queue
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.AppTestEnv.db
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Which song the saved queue says was playing. Home's Last played card and the player after the
 * app is closed both resume from it, so it must be the song that was actually playing.
 */
@RunWith(RobolectricTestRunner::class)
class QueueLastPlayedTest {
    private lateinit var queue: QueueRepository

    @Before
    fun setUp() {
        AppTestEnv.install()
        queue = QueueRepository()
    }

    @After
    fun tearDown() = AppTestEnv.uninstall()

    private fun songs(vararg ids: String) = ids.map { Child(it).apply { title = "Song $it" } }

    private fun playing() = queue.media[queue.lastPlayedMediaIndex].id

    /** What the player saves as a song starts or is paused, as it does in the service. */
    private fun play(index: Int, id: String, pausedAtMs: Long = 0) {
        db.queueDao().setLastPlayAt(index, id, System.currentTimeMillis())
        if (pausedAtMs > 0) db.queueDao().setPlayingChangedAt(index, id, pausedAtMs)
    }

    @Test
    fun tappingASongInAListSavesThatSongAsPlaying() {
        queue.insertAll(songs("a", "b", "c", "d", "e"), true, 0, 3)

        assertEquals("d", playing())
        assertEquals(3, queue.lastPlayedMediaIndex)
    }

    @Test
    fun aNewQueueForgetsThePreviousQueuesSong() {
        queue.insertAll(songs("a", "b", "c"), true, 0, 0)
        Thread.sleep(2)
        play(2, "c")

        // Start a new list that also contains "c", from its first song.
        queue.insertAll(songs("x", "c", "y"), true, 0, 0)

        assertEquals("x", playing())
    }

    @Test
    fun theNextSongTakesOverOnceItStarts() {
        queue.insertAll(songs("a", "b", "c"), true, 0, 0)
        Thread.sleep(2)
        play(1, "b")

        assertEquals("b", playing())
    }

    @Test
    fun reorderingTheQueueKeepsThePlayingSongAndWhereItWasPaused() {
        queue.insertAll(songs("a", "b", "c", "d"), true, 0, 0)
        Thread.sleep(2)
        play(2, "c", pausedAtMs = 61_000)

        // Dragging "c" to the top of the queue saves the whole queue again.
        queue.insertAll(songs("c", "a", "b", "d"), true, 0)

        assertEquals("c", playing())
        assertEquals(0, queue.lastPlayedMediaIndex)
        assertEquals(61_000, queue.lastPlayedMediaTimestamp)
    }

    @Test
    fun removingAnotherSongKeepsThePlayingSong() {
        queue.insertAll(songs("a", "b", "c", "d"), true, 0, 0)
        Thread.sleep(2)
        play(2, "c")

        queue.insertAll(songs("a", "c", "d"), true, 0)

        assertEquals("c", playing())
        assertEquals(1, queue.lastPlayedMediaIndex)
    }

    @Test
    fun addingSongsToTheQueueKeepsThePlayingSong() {
        queue.insertAll(songs("a", "b", "c"), true, 0, 1)

        queue.insertAll(songs("x", "y"), false, 3)

        assertEquals("b", playing())
        assertEquals(5, queue.media.size)
    }

    @Test
    fun aRepeatedSongComesBackAsTheCopyThatWasPlaying() {
        queue.insertAll(songs("a", "b", "a", "c"), true, 0, 0)
        Thread.sleep(2)
        play(2, "a", pausedAtMs = 61_000)

        // "b" is removed, so the second "a" is now at 1.
        queue.replaceAll(songs("a", "a", "c"), 1)

        assertEquals(1, queue.lastPlayedMediaIndex)
        assertEquals(61_000, queue.lastPlayedMediaTimestamp)
        assertEquals("the other copy was not paused there", 0, queue.media.map { it as Queue }[0].playingChanged)
    }

    @Test
    fun theOtherSongsKeepTheirMarksNextToARepeatedOne() {
        queue.insertAll(songs("a", "b", "a"), true, 0, 0)
        Thread.sleep(2)
        play(1, "b", pausedAtMs = 5_000)
        Thread.sleep(2)
        play(2, "a", pausedAtMs = 61_000)

        queue.replaceAll(songs("a", "a", "b"), 0)

        assertEquals(0, queue.lastPlayedMediaIndex)
        assertEquals(5_000, queue.media.map { it as Queue }[2].playingChanged)
    }

    @Test
    fun withoutAKnownPlaceTheMarksAreStillKept() {
        queue.insertAll(songs("a", "b", "c"), true, 0, 0)
        Thread.sleep(2)
        play(2, "c", pausedAtMs = 61_000)

        queue.replaceAll(songs("c", "a", "b"), -1)

        assertEquals("c", playing())
        assertEquals(61_000, queue.lastPlayedMediaTimestamp)
    }

    @Test
    fun withoutAKnownPlaceRemovingTheOtherCopyKeepsTheMarks() {
        queue.insertAll(songs("a", "b", "a"), true, 0, 0)
        Thread.sleep(2)
        play(2, "a", pausedAtMs = 61_000)

        queue.replaceAll(queue.media.drop(1), -1)

        assertEquals(1, queue.lastPlayedMediaIndex)
        assertEquals(61_000, queue.lastPlayedMediaTimestamp)
    }
}
