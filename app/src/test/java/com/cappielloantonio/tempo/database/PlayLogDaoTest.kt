package com.cappielloantonio.tempo.database

import com.cappielloantonio.tempo.model.PlayLog
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The device's play log behind Flashback, Best of, Your top songs and today's timeline. */
@RunWith(RobolectricTestRunner::class)
class PlayLogDaoTest {
    private val dao get() = AppTestEnv.db.playLogDao()

    @Before
    fun setUp() = AppTestEnv.installDatabase()

    @After
    fun tearDown() = AppTestEnv.uninstallDatabase()

    private fun play(song: String, at: Long, server: String? = "s1", album: String? = "al-$song") =
        dao.insert(PlayLog(songId = song, title = "T$song", artist = "A", artistId = "a", album = "Album $song", albumId = album,
            coverArtId = "c$song", duration = 180, playedAt = at, server = server))

    @Test
    fun betweenGivesOnePlaysInOrderWithinTheRangeEndExclusive() {
        play("b", 20); play("a", 10); play("c", 30); play("d", 5)

        assertEquals(listOf("a", "b"), dao.between("s1", 10, 30).map { it.songId })
    }

    @Test
    fun eachServerKeepsItsOwnLog() {
        play("mine", 10, "s1"); play("theirs", 10, "s2"); play("none", 10, null)

        assertEquals(listOf("mine"), dao.between("s1", 0, 100).map { it.songId })
        assertEquals(listOf("none"), dao.between(null, 0, 100).map { it.songId })
    }

    @Test
    fun topSongsCountsPlaysMostFirstAndKeepsTheDetails() {
        repeat(3) { play("hit", 10L + it) }
        play("once", 20)
        repeat(2) { play("twice", 30L + it) }
        play("outside", 500)

        val top = dao.topSongs("s1", 0, 100, 10)

        assertEquals(listOf("hit" to 3, "twice" to 2, "once" to 1), top.map { it.songId to it.plays })
        val hit = top.first()
        assertEquals("Thit", hit.title)
        assertEquals("Album hit", hit.album)
        assertEquals("al-hit", hit.albumId)
        assertEquals(180, hit.duration)
    }

    @Test
    fun topSongsBreaksTiesByTheLatestPlayAndHonoursTheLimit() {
        play("older", 10); play("newer", 20); play("third", 5)

        assertEquals(listOf("newer", "older"), dao.topSongs("s1", 0, 100, 2).map { it.songId })
    }

    @Test
    fun recentSongsGivesEachSongOnceAtItsLatestPlayAndLimitsSongsNotPlays() {
        play("old", 10)
        play("other server", 90, "s2")
        play("again", 20, album = "first"); play("again", 60, album = "latest"); play("again", 40, album = "middle")
        repeat(5) { play("loop", 70L + it) }

        val songs = dao.recentSongs("s1", 3)

        assertEquals(listOf("loop" to 74L, "again" to 60L, "old" to 10L), songs.map { it.songId to it.playedAt })
        assertEquals("the details are that play's", "latest", songs[1].albumId)
        assertEquals(listOf("loop", "again"), dao.recentSongs("s1", 2).map { it.songId })
    }

    @Test
    fun aPlayCountBecomesAPlayableSong() {
        play("x", 10)

        val song = dao.topSongs("s1", 0, 100, 1).single().toChild()

        assertEquals("x", song.id)
        assertEquals("Tx", song.title)
        assertEquals("al-x", song.albumId)
        assertEquals("cx", song.coverArtId)
        assertEquals(180, song.duration)
        assertEquals("music", song.type)
    }

    @Test
    fun recentGivesTheLatestPlaysFirst() {
        play("a", 10); play("b", 30); play("c", 20); play("theirs", 40, "s2")

        assertEquals(listOf("b", "c"), dao.recent("s1", 2).map { it.songId })
    }

    @Test
    fun firstPlayIsTheEarliestOrNothing() {
        assertNull(dao.firstPlay("s1"))
        play("b", 50); play("a", 20); play("other", 1, "s2")

        assertEquals(20L, dao.firstPlay("s1"))
    }
}
