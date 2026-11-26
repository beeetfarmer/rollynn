package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerNetworkFailure
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PlaylistAdderTest {
    private val client get() = AppTestEnv.subsonic.playlistClient
    private val ok = """{"status":"ok"}"""

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.installDatabase()
        AppTestEnv.setOnline()
        AppTestEnv.setPreference("allow_playlist_duplicates", false)
        `when`(client.updatePlaylist(any(), any(), any(), any(), any())).thenAnswerOk(ok)
        `when`(client.createPlaylist(any(), any(), any())).thenAnswerOk(ok)
    }

    @After
    fun tearDown() {
        AppTestEnv.uninstallDatabase()
        AppTestEnv.uninstall()
    }

    private fun holding(id: String, vararg songs: String) {
        val entries = songs.joinToString(",") { """{"id":"$it"}""" }
        `when`(client.getPlaylist(id)).thenAnswerOk("""{"status":"ok","playlist":{"id":"$id","entry":[$entries]}}""")
    }

    private fun add(
        into: List<PlaylistAdder.Into>,
        songs: List<String> = listOf("s1", "s2"),
        newNames: List<String> = emptyList(),
        duplicates: Boolean = false,
        public: Boolean? = null,
    ): PlaylistAdder.Outcome {
        var outcome: PlaylistAdder.Outcome? = null
        PlaylistAdder.add(songs, into, newNames, duplicates, public) { outcome = it }
        AppTestEnv.settle()
        return outcome!!
    }

    private fun undo(outcome: PlaylistAdder.Outcome): Boolean {
        var ok: Boolean? = null
        PlaylistAdder.undo(outcome) { ok = it }
        AppTestEnv.settle()
        return ok!!
    }

    @Test
    fun aPlaylistGetsOnlyTheSongsItLacks() {
        val outcome = add(listOf(PlaylistAdder.Into("p1", "Road", setOf("s1"))))

        verify(client).updatePlaylist("p1", null, null, arrayListOf("s2"), null)
        assertEquals(listOf(PlaylistAdder.Added("p1", "Road", listOf("s2"), false)), outcome.added)
        assertEquals("p1", Preferences.getRecentPlaylistIds().first())
    }

    @Test
    fun whatAPlaylistHoldsIsAskedForWhenNotKnownYet() {
        holding("p1", "s2")
        add(listOf(PlaylistAdder.Into("p1", "Road", null)))
        verify(client).updatePlaylist("p1", null, null, arrayListOf("s1"), null)
    }

    @Test
    fun aPlaylistHoldingEverythingIsSkipped() {
        val outcome = add(listOf(PlaylistAdder.Into("p1", "Road", setOf("s1", "s2"))))

        verify(client, never()).updatePlaylist(anyString(), isNull(), any(), any(), any())
        assertEquals(listOf("Road"), outcome.skipped)
        assertTrue(outcome.added.isEmpty())
    }

    @Test
    fun withDuplicatesAllowedEverythingIsAdded() {
        add(listOf(PlaylistAdder.Into("p1", "Road", setOf("s1", "s2"))), duplicates = true)
        verify(client).updatePlaylist("p1", null, null, arrayListOf("s1", "s2"), null)
    }

    @Test
    fun theVisibilityIsLeftAloneUnlessMadePublic() {
        add(listOf(PlaylistAdder.Into("p1", "Road", emptySet())), public = true)
        verify(client).updatePlaylist("p1", null, true, arrayListOf("s1", "s2"), null)
    }

    @Test
    fun aRefusalKeepsTheServersReason() {
        `when`(client.updatePlaylist(any(), any(), any(), any(), any()))
            .thenAnswerOk("""{"status":"failed","error":{"code":50,"message":"not the owner"}}""")
        val outcome = add(listOf(PlaylistAdder.Into("p1", "Road", emptySet())))
        assertEquals(listOf("Road" to "not the owner"), outcome.failed)
        assertTrue(outcome.added.isEmpty())
    }

    @Test
    fun aNetworkFailureIsReportedWithoutAReason() {
        `when`(client.updatePlaylist(any(), any(), any(), any(), any())).thenAnswerNetworkFailure()
        val outcome = add(listOf(PlaylistAdder.Into("p1", "Road", emptySet())))
        assertEquals(listOf("Road" to null), outcome.failed)
    }

    @Test
    fun aNewPlaylistIsMadeWithTheSongsAndRemembered() {
        `when`(client.playlists).thenAnswerOk(
            """{"status":"ok","playlists":{"playlist":[{"id":"old","name":"Rainy","created":"2020-01-01T00:00:00Z"},
               {"id":"n1","name":"Rainy","created":"2026-11-26T10:00:00Z"},{"id":"x","name":"Other"}]}}""",
        )
        val outcome = add(emptyList(), newNames = listOf("Rainy"))

        verify(client).createPlaylist(null, "Rainy", arrayListOf("s1", "s2"))
        assertEquals(listOf(PlaylistAdder.Added("n1", "Rainy", listOf("s1", "s2"), true)), outcome.added)
        assertEquals("n1", Preferences.getRecentPlaylistIds().first())
    }

    @Test
    fun undoTakesTheSongsOffTheEnd() {
        holding("p1", "a", "b", "s1", "s2")
        val outcome = PlaylistAdder.Outcome(listOf(PlaylistAdder.Added("p1", "Road", listOf("s1", "s2"), false)), emptyList(), emptyList())

        assertTrue(undo(outcome))
        verify(client).updatePlaylist("p1", null, null, null, arrayListOf(2, 3))
    }

    @Test
    fun undoDeletesAPlaylistItMade() {
        `when`(client.deletePlaylist("n1")).thenAnswerOk(ok)
        val outcome = PlaylistAdder.Outcome(listOf(PlaylistAdder.Added("n1", "Rainy", listOf("s1"), true)), emptyList(), emptyList())
        assertTrue(undo(outcome))
        verify(client).deletePlaylist("n1")
    }

    @Test
    fun undoLeavesAPlaylistThatChangedSince() {
        holding("p1", "s1", "s2", "added-later")
        val outcome = PlaylistAdder.Outcome(listOf(PlaylistAdder.Added("p1", "Road", listOf("s1", "s2"), false)), emptyList(), emptyList())

        assertFalse(undo(outcome))
        verify(client, never()).updatePlaylist(anyString(), isNull(), isNull(), isNull(), any())
    }

    @Test
    fun theMessageNamesTheSongAndThePlaylists() {
        val context = RuntimeEnvironment.getApplication()
        val song = listOf(Child("s1").apply { title = "Neon Tides" })
        val one = PlaylistAdder.Outcome(listOf(PlaylistAdder.Added("p1", "Road", listOf("s1"), false)), emptyList(), emptyList())
        assertEquals("Added “Neon Tides” to Road", PlaylistAdder.message(context, one, song))

        val two = one.copy(added = one.added + PlaylistAdder.Added("p2", "Gym", listOf("s1"), false))
        assertEquals("Added “Neon Tides” to 2 playlists", PlaylistAdder.message(context, two, song))

        val songs = listOf(Child("s1"), Child("s2"), Child("s3"))
        val mixed = PlaylistAdder.Outcome(two.added, listOf("Chill"), listOf("Smart" to "read only", "Off" to null))
        val lines = PlaylistAdder.message(context, mixed, songs).lines()
        assertEquals("Added 3 songs to 2 playlists", lines[0])
        assertTrue(lines[1], lines[1].contains("Chill"))
        assertEquals("Couldn’t add to Smart: read only", lines[2])
        assertTrue(lines[3], lines[3].contains("Off"))
    }

    @Test
    fun whatEachPlaylistHoldsComesBackPerPlaylist() {
        holding("p1", "s1", "zz")
        holding("p2")
        val seen = HashMap<String, Set<String>>()
        PlaylistAdder.fetchContents(listOf("p1", "p2"), setOf("s1", "s2")) { id, holds -> seen[id] = holds }
        AppTestEnv.settle()
        assertEquals(mapOf("p1" to setOf("s1"), "p2" to emptySet<String>()), seen)
    }
}
