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
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerHttpError
import com.cappielloantonio.tempo.testutil.thenAnswerNetworkFailure
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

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
        library()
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

    private fun playing(id: String, albumId: String?, artistId: String?, type: String = Constants.MEDIA_TYPE_MUSIC) {
        model.setPlaying(type, id, albumId, artistId)
    }

    /** The song details the player fetched last, which can still be the previous song's. */
    private fun fetched(song: Child?) {
        @Suppress("UNCHECKED_CAST")
        (model.liveMedia as MutableLiveData<Child?>).value = song
        settle()
    }

    private fun album(id: String) = `when`(AppTestEnv.subsonic.browsingClient.getAlbum(id))
    private fun artist(id: String) = `when`(AppTestEnv.subsonic.browsingClient.getArtist(id))

    /** The id of the item the page on top was opened with. */
    @Suppress("DEPRECATION")
    private fun openedAlbum() = activity.navController.currentBackStackEntry!!.arguments!!.getParcelable<AlbumID3>(Constants.ALBUM_OBJECT)!!.id
    @Suppress("DEPRECATION")
    private fun openedArtist() = activity.navController.currentBackStackEntry!!.arguments!!.getParcelable<ArtistID3>(Constants.ARTIST_OBJECT)!!.id

    private fun library() {
        for (n in 1..3) {
            album("al$n").thenAnswerOk("""{"album":{"id":"al$n","name":"Album $n"}}""")
            artist("ar$n").thenAnswerOk("""{"artist":{"id":"ar$n","name":"Artist $n"}}""")
        }
        album("gone").thenAnswerOk("""{"status":"failed","error":{"code":70,"message":"not found"}}""")
        artist("gone").thenAnswerOk("""{"status":"failed","error":{"code":70,"message":"not found"}}""")
        artist("down").thenAnswerNetworkFailure()
        album("down").thenAnswerHttpError()
    }

    @Test
    fun laterTracksDoNotReopenThePage() {
        playing("s1", "al1", "ar1")
        player.goToAlbum(); settle()
        assertEquals("al1", openedAlbum())
        player.goToArtist(); settle()
        assertEquals("ar1", openedArtist())

        playing("s2", "al2", "ar2"); settle()
        playing("s3", "al3", "ar3"); settle()
        assertEquals(1, pages(R.id.albumPageFragment))
        assertEquals(1, pages(R.id.artistPageFragment))
    }

    @Test
    fun aFailedLookupSaysSoInsteadOfOpeningThePreviousPage() {
        playing("s1", "al1", "ar1")
        player.goToAlbum(); settle()
        player.goToArtist(); settle()

        for (id in listOf("gone", "down", null)) {
            playing("s2", id, id)
            player.goToAlbum(); settle()
            assertEquals("Error retrieving album", toast())
            player.goToArtist(); settle()
            assertEquals("Error retrieving artist", toast())
        }
        assertEquals(1, pages(R.id.albumPageFragment))
        assertEquals(1, pages(R.id.artistPageFragment))
    }

    @Test
    fun idsChangedByRetaggingComeFromTheServersCopyOfTheSong() {
        playing("s1", "gone", "gone")
        fetched(Child("s1").apply { albumId = "al2"; artistId = "ar2" })
        player.goToAlbum(); settle()
        assertEquals("al2", openedAlbum())
        player.goToArtist(); settle()
        assertEquals("ar2", openedArtist())
    }

    @Test
    fun thePreviousSongsDetailsAreNotUsedWhileTheNewOnesLoad() {
        fetched(Child("s1").apply { albumId = "al1"; artistId = "ar1" })
        playing("s2", "al2", "ar2")
        player.goToAlbum(); settle()
        assertEquals("al2", openedAlbum())
        player.goToArtist(); settle()
        assertEquals("ar2", openedArtist())
    }

    @Test
    fun onlyTheLatestTapCountsWhileOneIsLoading() {
        val slow = AppTestEnv.apiResponse("""{"album":{"id":"slow"}}""")
        var answer: Callback<ApiResponse>? = null
        val call = mock<Call<ApiResponse>>()
        `when`(call.enqueue(any())).thenAnswer { answer = it.getArgument(0); null }
        album("slow").thenReturn(call)

        playing("s1", "slow", "ar1")
        player.goToAlbum(); settle()
        player.goToArtist(); settle()
        answer!!.onResponse(call, Response.success(slow)); settle()
        assertEquals(0, pages(R.id.albumPageFragment))
        assertEquals("ar1", openedArtist())
    }

    @Test
    fun radioHasNoAlbumOrArtistToOpen() {
        playing("r1", null, null, Constants.MEDIA_TYPE_RADIO)
        player.goToAlbum(); player.goToArtist(); settle()
        assertEquals(0, pages(R.id.albumPageFragment) + pages(R.id.artistPageFragment))
        assertNull(toast())
    }
}
