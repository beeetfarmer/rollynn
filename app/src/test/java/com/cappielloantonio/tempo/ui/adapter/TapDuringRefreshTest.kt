package com.cappielloantonio.tempo.ui.adapter

import android.os.Bundle
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.interfaces.ClickCallback
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A row tapped while its list is being refreshed (after notifyDataSetChanged, or while it is
 * leaving the screen) has no position yet. Taps like that used to read item -1 and crash the app;
 * now they are ignored. A row outside any RecyclerView is in exactly that state.
 */
@RunWith(RobolectricTestRunner::class)
class TapDuringRefreshTest {
    private val clicks = mutableListOf<String>()
    private val click = object : ClickCallback {
        override fun onMediaClick(bundle: Bundle) { clicks += "media" }
        override fun onMediaLongClick(bundle: Bundle) { clicks += "media long" }
        override fun onAlbumClick(bundle: Bundle) { clicks += "album" }
        override fun onAlbumLongClick(bundle: Bundle) { clicks += "album long" }
        override fun onArtistClick(bundle: Bundle) { clicks += "artist" }
        override fun onArtistLongClick(bundle: Bundle) { clicks += "artist long" }
    }

    @Before
    fun setUp() = AppTestEnv.install()

    @After
    fun tearDown() = AppTestEnv.uninstall()

    private val parent get() = FrameLayout(ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme))

    /** A row made and bound for item 0, but not in a list, so it has no position. */
    private fun <VH : RecyclerView.ViewHolder> unplaced(adapter: RecyclerView.Adapter<VH>): VH {
        val frame = parent
        val holder = adapter.onCreateViewHolder(frame, adapter.getItemViewType(0))
        adapter.bindViewHolder(holder, 0)
        frame.addView(holder.itemView)
        assertEquals(RecyclerView.NO_POSITION, holder.bindingAdapterPosition)
        return holder
    }

    private fun tapAndHold(holder: RecyclerView.ViewHolder) {
        holder.itemView.performClick()
        holder.itemView.performLongClick()
    }

    @Test
    fun aSongRowTappedMidRefreshIsIgnored() {
        val adapter = SongHorizontalAdapter(null, click, true, false, null)
        adapter.setItems((1..8).map { Child("s$it").apply { title = "Song $it" } })

        tapAndHold(unplaced(adapter))

        assertTrue(clicks.toString(), clicks.isEmpty())
    }

    @Test
    fun anAlbumCardTappedMidRefreshIsIgnored() {
        val adapter = AlbumCarouselAdapter(click, true)
        adapter.setItems(listOf(AlbumID3(id = "al", name = "Album")))

        tapAndHold(unplaced(adapter))

        assertTrue(clicks.toString(), clicks.isEmpty())
    }

    @Test
    fun anArtistCardTappedMidRefreshIsIgnored() {
        val adapter = ArtistCarouselAdapter(click)
        adapter.setItems(listOf(ArtistID3(id = "ar", name = "Artist")))

        tapAndHold(unplaced(adapter))

        assertTrue(clicks.toString(), clicks.isEmpty())
    }

    @Test
    fun aRowInAListStillOpens() {
        val adapter = AlbumCarouselAdapter(click, true)
        adapter.setItems(listOf(AlbumID3(id = "al", name = "Album")))
        val list = RecyclerView(parent.context).apply {
            layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context)
            this.adapter = adapter
            measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY))
            layout(0, 0, 1080, 1920)
        }

        list.getChildAt(0).performClick()

        assertEquals(listOf("album"), clicks)
    }
}
