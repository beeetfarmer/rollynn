package com.cappielloantonio.tempo.ui.menu

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.cappielloantonio.tempo.service.BaseMediaService
import com.cappielloantonio.tempo.subsonic.models.Child
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class TrackMenusTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun song(suffix: String?, bitrate: Int?) = Child("s").apply { this.suffix = suffix; this.bitrate = bitrate }

    @Test
    fun theOriginalLosslessFileIsCalledLossless() {
        assertEquals("Lossless", TrackMenus.quality(context, song("flac", 900), "raw", "0", local = false))
        assertTrue(TrackMenus.isLossless("FLAC"))
        assertFalse(TrackMenus.isLossless("mp3"))
        assertFalse(TrackMenus.isLossless(null))
    }

    @Test
    fun aLossyFileShowsItsBitrate() {
        assertEquals("320 kbps", TrackMenus.quality(context, song("mp3", 320), "raw", "0", local = false))
    }

    @Test
    fun aCapShowsTheLowerOfItAndTheFile() {
        assertEquals("192 kbps", TrackMenus.quality(context, song("flac", 900), "raw", "192", local = false))
        assertEquals("128 kbps", TrackMenus.quality(context, song("mp3", 128), "raw", "320", local = false))
    }

    @Test
    fun transcodingNamesTheFormat() {
        assertEquals("OPUS · 128 kbps", TrackMenus.quality(context, song("flac", 900), "opus", "128", local = false))
        assertEquals("OPUS", TrackMenus.quality(context, song("flac", 900), "opus", "0", local = false))
    }

    @Test
    fun aDownloadedSongPlaysAsItIs() {
        assertEquals("Lossless", TrackMenus.quality(context, song("flac", 900), "opus", "128", local = true))
    }

    @Test
    fun withNothingKnownThereIsNoQuality() {
        assertNull(TrackMenus.quality(context, null, "raw", "0", local = false))
        assertEquals("the suffix when there's no bitrate", "OGG", TrackMenus.quality(context, song("ogg", null), "raw", "0", local = false))
    }

    @Test
    fun detailsJoinWhatsThere() {
        val full = Child("s").apply { artist = "Juno Park"; album = "Night Swim EP"; duration = 232 }
        assertEquals("Juno Park · Night Swim EP · 3:52", TrackMenus.details(full, withDuration = true))
        assertEquals("Juno Park · Night Swim EP", TrackMenus.details(full, withDuration = false))
        assertEquals("Juno Park", TrackMenus.details(Child("s").apply { artist = "Juno Park"; album = " " }, withDuration = true))
    }

    @Test
    fun thePanelGoesBelowTheCardWhenItFits() {
        val (card, panel) = TrackQuickMenu.place(touchY = 300f, cardH = 80f, panelH = 400f, top = 50f, bottom = 2000f, gap = 8f)
        assertEquals(260f, card)
        assertEquals(348f, panel)
    }

    @Test
    fun nearTheBottomThePanelGoesAbove() {
        val (card, panel) = TrackQuickMenu.place(touchY = 1900f, cardH = 80f, panelH = 400f, top = 50f, bottom = 2000f, gap = 8f)
        assertEquals(1860f, card)
        assertEquals(1452f, panel)
    }

    @Test
    fun whenNeitherFitsTheCardMovesUpToMakeRoom() {
        val (card, panel) = TrackQuickMenu.place(touchY = 300f, cardH = 80f, panelH = 500f, top = 50f, bottom = 700f, gap = 8f)
        assertEquals(112f, card)
        assertEquals(200f, panel)
        assertTrue(panel + 500f <= 700f)
    }

    @Test
    fun theCardStaysOnScreen() {
        val (card, _) = TrackQuickMenu.place(touchY = 0f, cardH = 80f, panelH = 100f, top = 50f, bottom = 2000f, gap = 8f)
        assertEquals(50f, card)
    }

    @Test
    fun theSleepTimerSaysOffTheMinutesLeftOrEndOfSong() {
        assertEquals("Off", NowPlayingOptionsSheet.sleepLabel(context, 0, 0, 1000))
        assertEquals("23 min", NowPlayingOptionsSheet.sleepLabel(context, 1000 + 22 * 60_000 + 1, 30, 1000))
        assertEquals("End of song", NowPlayingOptionsSheet.sleepLabel(context, Long.MAX_VALUE, BaseMediaService.SLEEP_END_OF_SONG, 1000))
        assertEquals("a passed end is off", "Off", NowPlayingOptionsSheet.sleepLabel(context, 500, 15, 1000))
    }

    @Test
    fun speedsReadAsMultiples() {
        assertEquals("1×", NowPlayingOptionsSheet.speedLabel(1f))
        assertEquals("1.25×", NowPlayingOptionsSheet.speedLabel(1.25f))
        assertEquals("0.5×", NowPlayingOptionsSheet.speedLabel(0.5f))
        assertEquals("2×", NowPlayingOptionsSheet.speedLabel(2f))
    }

    @Test
    fun aCardWithEveryRowHiddenIsHiddenToo() {
        val root = LinearLayout(context)
        val card = LinearLayout(context).apply { tag = "options_card" }
        val row = TextView(context).apply { visibility = View.GONE }
        card.addView(row)
        root.addView(card)

        TrackMenus.tidyCards(root)
        assertEquals(View.GONE, card.visibility)

        row.visibility = View.VISIBLE
        TrackMenus.tidyCards(root)
        assertEquals(View.VISIBLE, card.visibility)
    }
}
