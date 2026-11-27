package com.cappielloantonio.tempo.ui.home

import android.view.ContextThemeWrapper
import com.bumptech.glide.load.resource.bitmap.Downsampler
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.glide.CustomGlideRequest
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Home's covers crop and round themselves, so their art loads untransformed and may be a
 * hardware bitmap: as software bitmaps, all of Home's covers were uploaded to the GPU again
 * every time the player closed over Home.
 */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class HomeCoverRequestTest {
    private lateinit var ui: HomeUi

    @Before
    fun setUp() {
        AppTestEnv.install()
        ui = HomeUi(ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme))
    }

    @After
    fun tearDown() = AppTestEnv.uninstall()

    @Test
    fun albumCoversMayBeHardwareBitmaps() {
        val request = ui.request("cover-1", CustomGlideRequest.ResourceType.Album)

        assertEquals(true, request.options.get(Downsampler.ALLOW_HARDWARE_CONFIG))
    }

    @Test
    fun albumCoversAreNotCroppedOrRoundedByGlide() {
        val request = ui.request("cover-1", CustomGlideRequest.ResourceType.Album)

        assertFalse("Glide's crop and rounding force a software bitmap", request.isTransformationSet)
        assertTrue(request.transformations.isEmpty())
    }

    @Test
    fun artistCirclesLoadTheSameWay() {
        val request = ui.request("artist-1", CustomGlideRequest.ResourceType.Artist)

        assertEquals(true, request.options.get(Downsampler.ALLOW_HARDWARE_CONFIG))
        assertTrue(request.transformations.isEmpty())
    }
}
