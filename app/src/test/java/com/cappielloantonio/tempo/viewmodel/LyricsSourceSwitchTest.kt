package com.cappielloantonio.tempo.viewmodel

import android.os.Looper
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.model.LyricsCache
import com.cappielloantonio.tempo.repository.LyricsRepository
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The now playing lyrics source switcher: each source shows its own lyrics, and lyrics saved on
 * the phone (often LRCLIB's copy) never take the server's place while live lyrics exist.
 */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class LyricsSourceSwitchTest {
    private lateinit var model: PlayerBottomSheetViewModel

    @Before
    fun setUp() {
        AppTestEnv.install()
        model = PlayerBottomSheetViewModel(App.getInstance())
        // Something must observe the LiveData for postValue to land.
        model.liveLyrics.observeForever { }
        model.liveLyricsList.observeForever { }
        model.lyricsSource.observeForever { }
        model.lyricsSourceSwitchAvailable.observeForever { }
    }

    private fun set(name: String, value: Any?) {
        PlayerBottomSheetViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.set(model, value)
    }

    private fun call(name: String, vararg args: Any?) {
        val method = PlayerBottomSheetViewModel::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }
        method.isAccessible = true
        method.invoke(model, *args)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun shown(): String? { idle(); return model.liveLyrics.value }

    private fun publish() { call("publishLyricsByPreferredSource"); idle() }

    private fun cache(text: String) { call("onCachedLyricsChanged", LyricsCache("song", lyrics = text)); idle() }

    /** Presses the switcher until it comes back round, collecting what each press showed. */
    private fun cycle(): Set<String?> {
        val seen = linkedSetOf(shown())
        repeat(3) { model.switchLyricsSource(); seen += shown() }
        return seen
    }

    @Test
    fun theSwitcherShowsEachSourcesOwnLyrics() {
        set("serverLyrics", "server words")
        set("lrcGetLyrics", "lrclib words")
        publish()

        val before = shown()
        assertEquals(PlayerBottomSheetViewModel.SWITCH_RESULT_SWITCHED, model.switchLyricsSource())
        val after = shown()

        assertTrue(before != after)
        assertEquals(setOf("server words", "lrclib words"), setOf(before, after))
    }

    @Test
    fun theLabelFollowsTheLyricsShown() {
        set("serverLyrics", "server words")
        set("lrcGetLyrics", "lrclib words")
        publish()

        repeat(2) {
            model.switchLyricsSource()
            val text = shown()
            val source = model.lyricsSource.value
            if (text == "server words") assertEquals(PlayerBottomSheetViewModel.LYRICS_SOURCE_SERVER, source)
            else assertEquals(PlayerBottomSheetViewModel.LYRICS_SOURCE_LRCLIB, source)
        }
    }

    @Test
    fun aSavedLrclibCopyDoesNotReplaceTheServersLyrics() {
        set("serverLyrics", "server words")
        set("lrcGetLyrics", "lrclib words")
        publish()
        // Auto-download saved LRCLIB's copy, and the saved lyrics arrive after the server's.
        cache("lrclib words")

        assertEquals(setOf("server words", "lrclib words"), cycle())
    }

    @Test
    fun aSavedCopyArrivingFirstIsReplacedByTheServer() {
        cache("lrclib words")
        assertEquals("lrclib words", shown())

        set("serverLyrics", "server words")
        set("lrcGetLyrics", "lrclib words")
        publish()

        assertEquals(setOf("server words", "lrclib words"), cycle())
    }

    @Test
    fun savedLyricsShowWhenNothingLiveIsAvailable() {
        cache("saved words")

        assertEquals("saved words", shown())
        assertEquals(PlayerBottomSheetViewModel.LYRICS_SOURCE_SERVER, model.lyricsSource.value)
    }

    @Test
    fun aSavedCopyIsNotCountedAsAnotherSource() {
        set("lrcGetLyrics", "lrclib words")
        publish()
        cache("lrclib words")

        assertFalse(model.lyricsSourceSwitchAvailable.value!!)
        assertEquals(PlayerBottomSheetViewModel.SWITCH_RESULT_NO_OTHER_SOURCE, model.switchLyricsSource())
        assertEquals("lrclib words", shown())
    }

    @Test
    fun aNewSongForgetsTheSavedLyrics() {
        cache("saved words")
        call("resetLyricsSources")
        publish()

        assertNull(shown())
    }

    // Auto-download

    private fun autoDownload() = AppTestEnv.setPreference("auto_download_lyrics", true)

    private fun saved(): LyricsCache? {
        val deadline = System.currentTimeMillis() + 5_000
        var found: LyricsCache? = null
        while (System.currentTimeMillis() < deadline) {
            found = LyricsRepository().getLyrics("song")
            if (found != null) break
            Thread.sleep(5)
        }
        return found
    }

    @Test
    fun lrclibIsSavedWhenTheServerAnsweredWithNone() {
        autoDownload()
        set("lrcGetLyrics", "lrclib words")
        call("saveLrcGetIfServerHasNone", Child("song"))

        assertEquals("lrclib words", saved()?.lyrics)
    }

    @Test
    fun lrclibIsNotSavedOverTheServersLyrics() {
        autoDownload()
        set("serverLyrics", "server words")
        set("lrcGetLyrics", "lrclib words")
        call("saveLrcGetIfServerHasNone", Child("song"))

        Thread.sleep(200)
        assertNull(LyricsRepository().getLyrics("song"))
    }
}
