package com.cappielloantonio.tempo.ui.fragment

import android.widget.EditText
import android.widget.TextView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LikedSort
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class LikedSongsFragmentTest {
    private val page = SongPageTestSupport()
    private val day = 24 * 60 * 60 * 1000L

    private fun iso(daysAgo: Int): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(System.currentTimeMillis() - daysAgo * day))

    private val starred get() = """{"status":"ok","starred2":{"song":[
        {"id":"s1","title":"Neon Tides","artist":"Halcyon Drive","album":"Night Shift","starred":"${iso(0)}"},
        {"id":"s2","title":"Beyoncé Song","artist":"Beyoncé","album":"Lemonade","starred":"${iso(2)}"},
        {"id":"s3","title":"Autumn","artist":"Arlo","album":"Leaves","starred":"${iso(60)}"}]}}"""

    @Before
    fun setUp() {
        AppTestEnv.install()
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        `when`(AppTestEnv.subsonic.albumSongListClient.starred2).thenAnswerOk(starred)
        page.start()
    }

    @After
    fun tearDown() = page.stop()

    private fun open() {
        page.activity.navController.navigate(R.id.likedSongsFragment)
        page.settle()
    }

    private val screen get() = page.current() as LikedSongsFragment
    private fun all() = page.rows { page.titles(it).size >= 5 }

    @Test
    fun theLikedTileOnThePlaylistsTabOpensLikedSongs() {
        page.activity.navController.navigate(R.id.playlistCatalogueFragment)
        page.settle()
        (page.current() as PlaylistCatalogueFragment).onLiked()
        page.settle()
        assertTrue(page.current() is LikedSongsFragment)
        assertEquals("Playlists", page.view<TextView>(R.id.page_back).text.toString())
    }

    @Test
    fun theMoreButtonOpensTheFloatingMenuWithQueueAndDownload() {
        open()
        all()
        page.view<android.view.View>(R.id.page_more).performClick()
        val menu = com.cappielloantonio.tempo.ui.menu.FloatingMenu.latest!!
        assertEquals(listOf("Play Next", "Add to Queue", "Download"), menu.labels())
        menu.dismiss()
    }

    @Test
    fun songsAreNewestFirstUnderDateGroups() {
        open()
        assertEquals(listOf("#This Week", "Neon Tides", "Beyoncé Song", "#Earlier", "Autumn"), page.titles(all()))
        assertEquals("Halcyon Drive · Night Shift", page.track(all(), "Neon Tides").subtitle)
    }

    @Test
    fun theHeaderCountsTheSongs() {
        open()
        all()
        assertEquals("3 songs · Updated today", page.view<TextView>(R.id.liked_count).text.toString())
    }

    @Test
    fun findingIgnoresAccentsAndSaysWhenNothingMatches() {
        open()
        all()
        page.view<EditText>(R.id.liked_find).setText("beyonce")
        assertEquals(listOf("#This Week", "Beyoncé Song"), page.titles(page.rows { page.titles(it).size == 2 }))

        page.view<EditText>(R.id.liked_find).setText("zzz")
        val none = page.rows { it.singleOrNull() is SongRow.Message }
        assertEquals(R.string.liked_no_matches, (none.single() as SongRow.Message).title)

        page.view<android.view.View>(R.id.liked_find_clear).performClick()
        assertEquals(5, page.titles(all()).size)
    }

    @Test
    fun theSortPillsReorderAndAreRemembered() {
        open()
        all()
        page.view<android.view.View>(R.id.liked_sort_title).performClick()
        assertEquals(listOf("Autumn", "Beyoncé Song", "Neon Tides"), page.titles(page.rows { it.firstOrNull() is SongRow.Track }))
        assertEquals(LikedSort.TITLE.name, Preferences.getLikedSort())

        page.view<android.view.View>(R.id.liked_sort_artist).performClick()
        assertEquals(listOf("Autumn", "Beyoncé Song", "Neon Tides"), page.titles(page.rows { page.track(it, "Autumn") == it.first() }))

        page.activity.onBackPressedDispatcher.onBackPressed()
        page.settle()
        open()
        assertTrue("reopens on the remembered sort",
            page.view<com.google.android.material.chip.Chip>(R.id.liked_sort_artist).isChecked)
    }

    @Test
    fun unlikingHidesTheSongAndUndoBringsItBackWithoutTellingTheServer() {
        open()
        screen.onHeart(page.track(all(), "Beyoncé Song"))
        val after = page.rows { page.titles(it).size == 4 }
        assertFalse("Beyoncé Song" in page.titles(after))
        assertEquals("2 songs · Updated today", page.view<TextView>(R.id.liked_count).text.toString())
        assertEquals("Removed “Beyoncé Song” from Liked Songs", page.snackbarText())

        page.snackbarAction()!!.performClick()
        page.settle()
        assertTrue("Beyoncé Song" in page.titles(page.rows { page.titles(it).size == 5 }))
        verify(AppTestEnv.subsonic.mediaAnnotationClient, never()).unstar(anyString(), isNull(), isNull())
    }

    @Test
    fun anUnlikeReachesTheServerOnceUndoRunsOut() {
        open()
        screen.onHeart(page.track(all(), "Autumn"))
        page.settle()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        page.settle()
        verify(AppTestEnv.subsonic.mediaAnnotationClient).unstar("s3", null, null)
        assertFalse("Autumn" in page.titles(page.rows { page.titles(it).size == 3 }))
    }

    @Test
    fun leavingThePageSendsPendingUnlikes() {
        open()
        screen.onHeart(page.track(all(), "Neon Tides"))
        page.settle()
        page.activity.onBackPressedDispatcher.onBackPressed()
        page.settle()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        page.settle()
        verify(AppTestEnv.subsonic.mediaAnnotationClient).unstar("s1", null, null)
    }

    @Test
    fun rowsHaveAHeartToUnlikeAndReadOutTheirDetails() {
        open()
        all()
        page.layOut()
        val position = page.songs.currentList.indexOfFirst { (it as? SongRow.Track)?.song?.title == "Neon Tides" }
        val holder = page.recycler.findViewHolderForAdapterPosition(position + 1)!!
        val heart = holder.itemView.findViewById<android.view.View>(R.id.song_heart)
        assertTrue(heart.isShown)
        assertEquals("Remove Neon Tides from Liked Songs", heart.contentDescription)
        assertEquals("Neon Tides, Halcyon Drive · Night Shift", holder.itemView.contentDescription)
    }

    @Test
    fun theNowPlayingSongIsHighlighted() {
        open()
        all()
        page.activity.let { androidx.lifecycle.ViewModelProvider(it)[com.cappielloantonio.tempo.viewmodel.PlaybackViewModel::class.java] }
            .update("s1", true)
        page.settle()
        page.layOut()
        val position = page.songs.currentList.indexOfFirst { (it as? SongRow.Track)?.song?.id == "s1" }
        val row = page.recycler.findViewHolderForAdapterPosition(position + 1)!!.itemView
        assertTrue(row.findViewById<android.view.View>(R.id.song_equalizer).isShown)
        assertTrue(row.contentDescription.contains("now playing"))
    }

    @Test
    fun autoDownloadShowsAChipInsteadOfTheDownloadButton() {
        open()
        all()
        assertTrue(page.view<android.view.View>(R.id.liked_download).isShown)
        assertFalse(page.view<android.view.View>(R.id.liked_auto_download).isShown)

        page.activity.onBackPressedDispatcher.onBackPressed()
        AppTestEnv.setPreference("sync_starred_tracks_for_offline_use", true)
        open()
        all()
        assertTrue(page.view<android.view.View>(R.id.liked_auto_download).isShown)
        assertFalse(page.view<android.view.View>(R.id.liked_download).isShown)
    }

    @Test
    fun offlineShowsTheLikedSongsOnTheDevice() {
        AppTestEnv.db.downloadDao().insert(Download("d1").apply { downloadState = 1; title = "Saved"; starred = Date() })
        AppTestEnv.db.downloadDao().insert(Download("d2").apply { downloadState = 1; title = "Not liked" })
        NetworkUtil.setServerReachable(false)
        open()
        val rows = page.rows { page.titles(it).isNotEmpty() }
        assertEquals(listOf("#This Week", "Saved"), page.titles(rows))
        assertTrue(page.track(rows, "Saved").downloaded)
        assertFalse("downloading needs the server", page.view<android.view.View>(R.id.liked_download).isShown)
    }

    @Test
    fun noLikedSongsSaysSo() {
        `when`(AppTestEnv.subsonic.albumSongListClient.starred2).thenAnswerOk("""{"status":"ok","starred2":{}}""")
        open()
        val rows = page.rows { it.singleOrNull() is SongRow.Message }
        assertEquals(R.string.liked_empty, (rows.single() as SongRow.Message).title)
        assertFalse(page.view<android.view.View>(R.id.page_play).isEnabled)
    }

    @Test
    fun playingFollowsTheOrderShown() {
        open()
        all()
        page.view<android.view.View>(R.id.liked_sort_title).performClick()
        page.rows { it.firstOrNull() is SongRow.Track }
        assertEquals(listOf("s3", "s2", "s1"), screen.queue().map { it.id })
    }
}
