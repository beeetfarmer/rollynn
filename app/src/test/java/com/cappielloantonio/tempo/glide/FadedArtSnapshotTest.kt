package com.cappielloantonio.tempo.glide

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.ImageView
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The art a cover header keeps on screen while the next cover loads, instead of a flat placeholder. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class FadedArtSnapshotTest {
    private fun header(width: Int = 120, height: Int = 80) = ImageView(RuntimeEnvironment.getApplication()).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun art(color: Int) = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun anEmptyHeaderHasNothingToKeep() {
        assertNull(CustomGlideRequest.snapshot(header()))
    }

    @Test
    fun aHeaderNotLaidOutYetHasNothingToKeep() {
        val view = ImageView(RuntimeEnvironment.getApplication()).apply { setImageBitmap(art(Color.RED)) }

        assertNull(CustomGlideRequest.snapshot(view))
    }

    @Test
    fun theCopyLooksLikeTheHeaderAtItsSize() {
        val view = header().apply { setImageBitmap(art(Color.rgb(20, 200, 40))) }

        val copy = (CustomGlideRequest.snapshot(view) as BitmapDrawable).bitmap

        assertEquals(120, copy.width)
        assertEquals(80, copy.height)
        assertEquals(Color.rgb(20, 200, 40), copy.getPixel(60, 40))
        assertEquals(Color.rgb(20, 200, 40), copy.getPixel(2, 2))
    }

    @Test
    fun theCopyOutlivesTheOriginalBeingRecycled() {
        val original = art(Color.BLUE)
        val view = header().apply { setImageBitmap(original) }

        val copy = (CustomGlideRequest.snapshot(view) as BitmapDrawable).bitmap
        view.setImageDrawable(null)
        original.recycle()

        assertNotSame(original, copy)
        assertEquals(Color.BLUE, copy.getPixel(10, 10))
    }
}
