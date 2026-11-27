package com.cappielloantonio.tempo.ui.dialog

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.AddRecentAdapter
import com.cappielloantonio.tempo.ui.adapter.AddToPlaylistAdapter
import com.cappielloantonio.tempo.ui.fragment.SongPageTestSupport
import com.cappielloantonio.tempo.ui.menu.TrackMenus
import com.cappielloantonio.tempo.util.AddRow
import com.cappielloantonio.tempo.util.Containment
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Add to Playlist: what's being added, the lists, picking, making a new playlist, and adding. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class PlaylistChooserDialogTest {
    private val page = SongPageTestSupport()
    private val client get() = AppTestEnv.subsonic.playlistClient
    private val song = Child("s1").apply { title = "Neon Tides"; artist = "Halcyon Drive"; album = "Neon Tides" }

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        AppTestEnv.setPreference("allow_playlist_duplicates", false)
        `when`(client.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"ln","name":"Late Night Drive","owner":"me","songCount":42},
            {"id":"hw","name":"Highway Anthems","owner":"me","songCount":36},
            {"id":"mm","name":"Monsoon Mornings","owner":"me","songCount":28}]}}""")
        `when`(client.getPlaylist("ln")).thenAnswerOk("""{"status":"ok","playlist":{"id":"ln","entry":[{"id":"s1"}]}}""")
        `when`(client.getPlaylist("hw")).thenAnswerOk("""{"status":"ok","playlist":{"id":"hw","entry":[]}}""")
        `when`(client.getPlaylist("mm")).thenAnswerOk("""{"status":"ok","playlist":{"id":"mm","entry":[]}}""")
        `when`(client.updatePlaylist(anyString(), isNull(), any(), any(), any())).thenAnswerOk("""{"status":"ok"}""")
        `when`(client.createPlaylist(any(), any(), any())).thenAnswerOk("""{"status":"ok"}""")
        page.start()
        val folder = AppTestEnv.db.playlistFolderDao().insertFolder(PlaylistFolder(name = "Road Trips"))
        AppTestEnv.db.playlistFolderDao().assignPlaylists(listOf(PlaylistFolderEntry("ln", folder, 0), PlaylistFolderEntry("hw", folder, 1)))
    }

    @After
    fun tearDown() = page.stop()

    private fun open(songs: List<Child> = listOf(song)): PlaylistChooserDialog {
        TrackMenus.addToPlaylist(page.activity, songs)
        page.settle()
        return dialog()!!
    }

    private fun dialog() = page.activity.supportFragmentManager.fragments.filterIsInstance<PlaylistChooserDialog>().firstOrNull()
    private fun <T : View> PlaylistChooserDialog.v(id: Int): T = requireView().findViewById(id)
    private fun PlaylistChooserDialog.text(id: Int) = v<TextView>(id).text.toString()

    private fun PlaylistChooserDialog.rows(check: (List<AddRow>) -> Boolean = { true }): List<AddRow> {
        val deadline = System.currentTimeMillis() + 5_000
        while (true) {
            page.settle()
            val list = (v<RecyclerView>(R.id.add_list).adapter as AddToPlaylistAdapter).currentList
            if (check(list)) return list
            if (System.currentTimeMillis() > deadline) throw AssertionError("rows are $list")
            Thread.sleep(5)
        }
    }

    private fun PlaylistChooserDialog.recents() = (v<RecyclerView>(R.id.add_recent).adapter as AddRecentAdapter).currentList
    private fun PlaylistChooserDialog.keys() = rows().map { it.key }

    /** Lays the list out and taps the row for [key]. */
    private fun PlaylistChooserDialog.tap(key: String) {
        val list = v<RecyclerView>(R.id.add_list)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(20000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 20000)
        val index = rows().indexOfFirst { it.key == key }
        list.findViewHolderForAdapterPosition(index)!!.itemView.performClick()
        page.settle()
    }

    private fun toast(): String? = page.activity.window.decorView.findViewWithTag<android.view.ViewGroup>("top_toast")
        ?.let { (it.getChildAt(1) as TextView).text.toString() }

    @Test
    fun theCardSaysWhatsBeingAdded() {
        val d = open()
        assertEquals("ADDING 1 SONG", d.text(R.id.add_song_overline).uppercase())
        assertEquals("Neon Tides", d.text(R.id.add_song_title))
        assertEquals("Halcyon Drive", d.text(R.id.add_song_artist))
    }

    @Test
    fun severalSongsFromOneAlbumShowTheAlbum() {
        val songs = (1..11).map { Child("a$it").apply { title = "T$it"; artist = "Juno"; album = "Night Swim" } }
        val d = open(songs)
        assertEquals("ADDING 11 SONGS", d.text(R.id.add_song_overline).uppercase())
        assertEquals("Night Swim", d.text(R.id.add_song_title))
    }

    @Test
    fun foldersHoldTheirPlaylistsAndTheRestAreLoose() {
        val d = open()
        assertEquals(listOf("f1", "mm"), d.rows { it.size == 2 }.map { it.key })
        val folder = d.rows()[0] as AddRow.Folder
        assertEquals("Road Trips", folder.folder.name)
        assertEquals(2, folder.playlistCount)
    }

    @Test
    fun everyPlaylistOnThePlaylistsTabIsOfferedIncludingOthersAndReadOnly() {
        `when`(client.playlists).thenAnswerOk("""{"status":"ok","playlists":{"playlist":[
            {"id":"mm","name":"Monsoon Mornings","owner":"me","songCount":28},
            {"id":"smart","name":"Smart Mix","owner":"me","readonly":true},
            {"id":"riya","name":"Riya's Mix","owner":"riya"}]}}""")
        `when`(client.getPlaylist("smart")).thenAnswerOk("""{"status":"ok","playlist":{"id":"smart","entry":[]}}""")
        `when`(client.getPlaylist("riya")).thenAnswerOk("""{"status":"ok","playlist":{"id":"riya","entry":[]}}""")
        val d = open()
        assertEquals(listOf("mm", "riya", "smart"), d.rows { it.size == 3 }.map { it.key })
    }

    @Test
    fun openingAFolderShowsItsPlaylistsAndIsRemembered() {
        val d = open()
        d.rows { it.size == 2 }
        d.tap("f1")
        assertEquals(listOf("f1", "ln", "hw", "mm"), d.rows { it.size == 4 }.map { it.key })
        assertEquals(1, Preferences.getAddToPlaylistOpenFolders().size)
    }

    @Test
    fun aPlaylistAlreadyHoldingTheSongSaysSoAndCantBePicked() {
        Preferences.setAddToPlaylistOpenFolders(setOf(1L))
        val d = open()
        val ln = d.rows { r -> r.any { it is AddRow.Item && it.key == "ln" && it.containment == Containment.All } }
            .single { it.key == "ln" } as AddRow.Item
        assertFalse(ln.enabled)
        assertTrue(ln.checked)
        d.tap("ln")
        assertEquals("Select playlists", d.text(R.id.add_cta))
    }

    @Test
    fun pickingPlaylistsCountsThemOnTheButton() {
        Preferences.setAddToPlaylistOpenFolders(setOf(1L))
        val d = open()
        d.rows { it.size == 4 }
        assertFalse(d.v<View>(R.id.add_cta).isEnabled)
        assertEquals("Select playlists", d.text(R.id.add_cta))

        d.tap("mm")
        assertEquals("Add to 1 Playlist", d.text(R.id.add_cta))
        d.tap("hw")
        assertEquals("Add to 2 Playlists", d.text(R.id.add_cta))
        assertTrue(d.v<View>(R.id.add_cta).isEnabled)
        d.tap("hw")
        assertEquals("Add to 1 Playlist", d.text(R.id.add_cta))
    }

    @Test
    fun searchingHidesRecentsAndFlattensTheList() {
        Preferences.addRecentPlaylistId("mm")
        val d = open()
        d.rows { it.size == 2 }
        assertTrue(d.recents().isNotEmpty())
        d.v<EditText>(R.id.add_find).setText("way")
        assertEquals(listOf("hw"), d.rows { it.size == 1 }.map { it.key })
        assertTrue(d.recents().isEmpty())
        assertFalse(d.v<View>(R.id.add_recent).isShown)

        d.v<EditText>(R.id.add_find).setText("nothing like it")
        d.rows { it.isEmpty() }
        assertEquals("No playlists match. Create a new one above.", d.text(R.id.add_empty))
    }

    @Test
    fun theLastUsedPlaylistLeadsTheRecentRow() {
        Preferences.addRecentPlaylistId("hw")
        val d = open()
        d.rows { it.size == 2 }
        assertEquals("hw", d.recents().first().key)
    }

    @Test
    fun aNewPlaylistIsMadeInlineAndTickedOnTop() {
        val d = open()
        d.rows { it.size == 2 }
        d.v<View>(R.id.add_new_row).performClick()
        page.settle()
        assertTrue(d.v<View>(R.id.add_new_editor).isShown)
        d.v<EditText>(R.id.add_new_name).setText("Rainy Day Drive")
        d.v<View>(R.id.add_new_create).performClick()
        page.settle()

        val top = d.rows()[0] as AddRow.Item
        assertEquals("Rainy Day Drive", top.target.name)
        assertTrue(top.selected)
        assertFalse(d.v<View>(R.id.add_new_editor).isShown)
        assertEquals("Add to 1 Playlist", d.text(R.id.add_cta))
    }

    @Test
    fun anEmptyNameBecomesNewPlaylist() {
        val d = open()
        d.rows { it.size == 2 }
        d.v<View>(R.id.add_new_row).performClick()
        d.v<View>(R.id.add_new_create).performClick()
        page.settle()
        assertEquals("New Playlist", (d.rows()[0] as AddRow.Item).target.name)
    }

    @Test
    fun addingClosesTheScreenAndOffersUndo() {
        val d = open()
        d.rows { it.size == 2 }
        d.tap("mm")
        d.v<View>(R.id.add_cta).performClick()
        page.settle()

        assertNull(dialog())
        verify(client).updatePlaylist("mm", null, null, arrayListOf("s1"), null)
        assertEquals("Added “Neon Tides” to Monsoon Mornings", toast())
        assertTrue(page.activity.window.decorView.findViewById<View>(R.id.top_toast_action).isShown)
    }

    @Test
    fun theSwitchMakesThePlaylistsPublic() {
        val d = open()
        d.rows { it.size == 2 }
        d.v<android.widget.CompoundButton>(R.id.add_public).isChecked = true
        d.tap("mm")
        d.v<View>(R.id.add_cta).performClick()
        page.settle()
        verify(client).updatePlaylist("mm", null, true, arrayListOf("s1"), null)
    }

    @Test
    fun cancelLeavesWithoutChanges() {
        val d = open()
        d.tap("mm")
        d.v<View>(R.id.add_cancel).performClick()
        page.settle()
        assertNull(dialog())
        verify(client, org.mockito.Mockito.never()).updatePlaylist(anyString(), isNull(), any(), any(), any())
    }
}
