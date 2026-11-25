package com.cappielloantonio.tempo.ui.fragment

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.os.bundleOf
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class PlaylistEditFragmentTest {
    private val page = SongPageTestSupport()
    private val client get() = AppTestEnv.subsonic.playlistClient
    private val playlist = Playlist("p1", "Late Night Drive", 0, 3, null).apply { owner = "me"; comment = "City lights" }

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(client.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[{"id":"p1","name":"Late Night Drive","owner":"me","comment":"City lights"}]}}""")
        `when`(client.getPlaylist("p1")).thenAnswerOk("""{"status":"ok","playlist":{"id":"p1","name":"x","entry":[
            {"id":"s1","title":"One","artist":"A"},{"id":"s2","title":"Two","artist":"B"},{"id":"s3","title":"Three","artist":"C"}]}}""")
        `when`(client.updatePlaylistDetails(anyString(), anyString(), anyString())).thenAnswerOk("""{"status":"ok"}""")
        `when`(client.replacePlaylistSongs(anyString(), any())).thenAnswerOk("""{"status":"ok"}""")
        `when`(client.deletePlaylist(anyString())).thenAnswerOk("""{"status":"ok"}""")
        page.start()
        page.activity.navController.navigate(R.id.playlistCatalogueFragment)
        page.settle()
        page.activity.navController.navigate(R.id.playlistPageFragment, bundleOf(Constants.PLAYLIST_OBJECT to playlist, "is_offline" to false))
        page.settle()
        page.activity.navController.navigate(R.id.playlistEditFragment, bundleOf(Constants.PLAYLIST_OBJECT to playlist))
        page.settle()
    }

    @After
    fun tearDown() = page.stop()

    private val screen get() = page.current() as PlaylistEditFragment
    private fun songs() = page.rows { it.size == 3 }
    private fun <T : View> view(id: Int): T = page.view(id)

    @Test
    fun showsTheDetailsAsFieldsAndTheSongsWithEditControls() {
        songs()
        assertEquals("Late Night Drive", view<EditText>(R.id.edit_name).text.toString())
        assertEquals("City lights", view<EditText>(R.id.edit_description).text.toString())
        assertEquals("Songs · 3", view<TextView>(R.id.edit_songs_label).text.toString())
        page.layOut()
        val row = page.recycler.findViewHolderForAdapterPosition(1)!!.itemView
        assertTrue(row.findViewById<View>(R.id.song_remove).isShown)
        assertTrue(row.findViewById<View>(R.id.song_drag).isShown)
        assertFalse(row.findViewById<View>(R.id.song_more).isShown)
        assertEquals("Remove One", row.findViewById<View>(R.id.song_remove).contentDescription)
    }

    @Test
    fun removingASongAndSavingSendsTheRestInOrder() {
        screen.onRemove(page.track(songs(), "Two"))
        page.rows { it.size == 2 }
        assertEquals("Songs · 2", view<TextView>(R.id.edit_songs_label).text.toString())
        view<View>(R.id.edit_save).performClick()
        page.settle()
        verify(client).replacePlaylistSongs("p1", arrayListOf("s1", "s3"))
        verify(client, never()).updatePlaylistDetails(anyString(), anyString(), anyString())
        assertTrue("back on the playlist", page.current() is PlaylistPageFragment)
    }

    @Test
    fun renamingSendsOnlyTheDetails() {
        songs()
        view<EditText>(R.id.edit_name).setText("Late Night Drive 2")
        view<EditText>(R.id.edit_description).setText("Windows down")
        view<View>(R.id.edit_save).performClick()
        page.settle()
        verify(client).updatePlaylistDetails("p1", "Late Night Drive 2", "Windows down")
        verify(client, never()).replacePlaylistSongs(anyString(), any())
        assertTrue(page.current() is PlaylistPageFragment)
    }

    @Test
    fun savingWithoutChangesJustGoesBack() {
        songs()
        view<View>(R.id.edit_save).performClick()
        page.settle()
        verify(client, never()).updatePlaylistDetails(anyString(), anyString(), anyString())
        verify(client, never()).replacePlaylistSongs(anyString(), any())
        assertTrue(page.current() is PlaylistPageFragment)
    }

    @Test
    fun anEmptyNameIsRefused() {
        songs()
        view<EditText>(R.id.edit_name).setText("  ")
        view<View>(R.id.edit_save).performClick()
        page.settle()
        assertTrue(page.current() is PlaylistEditFragment)
        assertTrue(view<EditText>(R.id.edit_name).error != null)
    }

    @Test
    fun aRefusedSaveStaysAndSaysSo() {
        `when`(client.updatePlaylistDetails(anyString(), anyString(), anyString())).thenAnswerOk("""{"status":"failed"}""")
        songs()
        view<EditText>(R.id.edit_name).setText("New")
        view<View>(R.id.edit_save).performClick()
        page.settle()
        assertTrue(page.current() is PlaylistEditFragment)
        assertEquals("Couldn’t save the playlist", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun cancelDiscardsTheChanges() {
        songs()
        screen.onRemove(page.track(songs(), "One"))
        view<View>(R.id.edit_cancel).performClick()
        page.settle()
        assertTrue(page.current() is PlaylistPageFragment)
        verify(client, never()).replacePlaylistSongs(anyString(), any())
    }

    @Test
    fun deletingLeavesPastThePlaylist() {
        songs()
        page.layOut()
        page.recycler.findViewHolderForAdapterPosition(4)!!.itemView.findViewById<View>(R.id.edit_delete).performClick()
        val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        page.settle()
        verify(client).deletePlaylist("p1")
        assertTrue(page.current() is PlaylistCatalogueFragment)
    }
}
