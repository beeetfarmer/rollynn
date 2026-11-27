package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import androidx.media3.common.MediaMetadata
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Changing track: the player keeps the old art until the new song's details arrive, and the
 * colours below follow the cover's new art rather than arriving before it.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerCoverChangeTest {
    @Before
    fun setUp() = AppTestEnv.install()

    @After
    fun tearDown() = AppTestEnv.uninstall()

    private fun song(cover: String?) = MediaMetadata.Builder().setTitle("Love Dive")
        .setExtras(Bundle().apply { putString("id", "s1"); putString("coverArtId", cover) }).build()

    @Test
    fun theEmptyStandInBetweenTracksIsSkipped() {
        assertTrue(PlayerCoverFragment.isInterim(MediaMetadata.EMPTY))
        assertTrue(PlayerCoverFragment.isInterim(null))
    }

    @Test
    fun aRealSongIsDrawnEvenWithoutArt() {
        assertFalse(PlayerCoverFragment.isInterim(song("al-1")))
        assertFalse("A song with no art still shows the placeholder", PlayerCoverFragment.isInterim(song(null)))
    }

    @Test
    fun theCoverReportsWhichArtIsOnScreenAndItsColour() {
        val model = PlayerBottomSheetViewModel(RuntimeEnvironment.getApplication())
        assertNull(model.coverShown.value)

        model.setCoverShown("al-1", 0xFF2040A0.toInt())
        model.setCoverShown("al-2", 0xFF10C020.toInt())

        assertEquals("al-2", model.coverShown.value!!.first)
        assertEquals(0xFF10C020.toInt(), model.coverShown.value!!.second)
    }
}
