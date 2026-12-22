package com.cappielloantonio.tempo.ui.fragment

import android.annotation.SuppressLint
import android.content.ComponentName
import android.os.Looper
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** Go to album and Go to artist from the player: one tap opens one page, and only then. */
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class PlayerGoToTest {
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var player: PlayerControllerFragment
    private val activity get() = controller.get()
    private val model get() = ViewModelProvider(activity)[PlayerBottomSheetViewModel::class.java]

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
        player = PlayerControllerFragment()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, player).commitNow()
        settle()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); AppTestEnv.settle() }

    /** How many times the page is on the back stack, so how many Backs it takes to leave it. */
    @SuppressLint("RestrictedApi")
    private fun pages(destination: Int) = activity.navController.currentBackStack.value.count { it.destination.id == destination }

    private fun toast() = activity.window.decorView.findViewWithTag<ViewGroup>("top_toast")
        ?.let { (it.getChildAt(1) as TextView).text.toString() }

    private fun loaded(album: AlbumID3?, artist: ArtistID3?) {
        @Suppress("UNCHECKED_CAST")
        (model.liveAlbum as MutableLiveData<AlbumID3?>).value = album
        @Suppress("UNCHECKED_CAST")
        (model.liveArtist as MutableLiveData<ArtistID3?>).value = artist
        settle()
    }

    @Test
    fun laterTracksDoNotReopenThePage() {
        loaded(AlbumID3(id = "al1"), ArtistID3(id = "ar1"))
        player.goToAlbum(); settle()
        player.goToArtist(); settle()
        assertEquals(1, pages(R.id.albumPageFragment))
        assertEquals(1, pages(R.id.artistPageFragment))

        loaded(AlbumID3(id = "al2"), ArtistID3(id = "ar2"))
        loaded(AlbumID3(id = "al3"), ArtistID3(id = "ar3"))
        assertEquals(1, pages(R.id.albumPageFragment))
        assertEquals(1, pages(R.id.artistPageFragment))
    }

    @Test
    fun aTapWithNothingToOpenSaysSoAndDoesNotFireLater() {
        loaded(null, null)
        player.goToArtist(); settle()
        assertEquals("Error retrieving artist", toast())
        player.goToAlbum(); settle()

        loaded(AlbumID3(id = "al1"), ArtistID3(id = "ar1"))
        assertEquals(0, pages(R.id.albumPageFragment))
        assertEquals(0, pages(R.id.artistPageFragment))
    }
}
