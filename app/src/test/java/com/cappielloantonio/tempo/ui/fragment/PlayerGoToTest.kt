package com.cappielloantonio.tempo.ui.fragment

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.Download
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
import com.cappielloantonio.tempo.ui.dialog.TrackInfoDialog
import com.cappielloantonio.tempo.ui.fragment.bottomsheetdialog.SongBottomSheetDialog
import com.cappielloantonio.tempo.ui.menu.OptionPickerSheet
import com.cappielloantonio.tempo.ui.menu.TrackQuickMenu
import com.cappielloantonio.tempo.util.AssetLinkUtil
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.MappingUtil
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.viewmodel.PlayerBottomSheetViewModel
import java.util.concurrent.TimeUnit
import okio.Timeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.never
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.mockito.stubbing.OngoingStubbing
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
        for (n in 1..2) song("s$n").thenAnswerNetworkFailure()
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

    private val heldTimeout = Timeout()

    /** Holds the answer to a request back until the returned function is called with it. */
    private fun hold(request: () -> OngoingStubbing<Call<ApiResponse>>): (String) -> Unit {
        val waiting = mutableListOf<Callback<ApiResponse>>()
        val call = mock<Call<ApiResponse>>()
        `when`(call.timeout()).thenReturn(heldTimeout)
        `when`(call.enqueue(any())).thenAnswer { waiting += it.getArgument<Callback<ApiResponse>>(0); null }
        request().thenReturn(call)
        return { json ->
            waiting.toList().forEach { it.onResponse(call, Response.success(AppTestEnv.apiResponse(json))) }
            settle()
        }
    }

    private fun song(id: String) = `when`(AppTestEnv.subsonic.browsingClient.getSong(id))

    private val duet = """{"song":{"id":"s1","artistId":"ar1","artists":[{"id":"ar1","name":"Artist 1"},{"id":"ar2","name":"Artist 2"}]}}"""

    @Test
    fun onlyTheLatestTapCountsWhileOneIsLoading() {
        val answer = hold { album("slow") }
        song("s1").thenAnswerNetworkFailure()
        playing("s1", "slow", "ar1")
        player.goToAlbum(); settle()
        player.goToArtist(); settle()
        answer("""{"album":{"id":"slow"}}""")
        assertEquals(0, pages(R.id.albumPageFragment))
        assertEquals("ar1", openedArtist())
    }

    @Test
    fun askingWhichArtistDropsAnAlbumStillLoading() {
        val answer = hold { album("slow") }
        song("s1").thenAnswerOk(duet)
        playing("s1", "slow", "ar1")
        player.goToAlbum(); settle()
        player.goToArtist(); settle()
        answer("""{"album":{"id":"slow"}}""")
        assertNotNull(picker())
        assertEquals(0, pages(R.id.albumPageFragment))
    }

    @Test
    fun aTapBeforeTheSongsDetailsLoadStillAsksWhichArtist() {
        val answer = hold { song("s1") }
        playing("s1", "al1", "ar1")
        player.goToArtist(); player.goToArtist(); settle()
        assertNull(picker())
        // The next song starting meanwhile doesn't change which song the tap was for.
        playing("s2", "al3", "ar3")
        answer(duet)
        assertEquals(listOf("Artist 1", "Artist 2"), labels(picker()!!))
        assertEquals(0, pages(R.id.artistPageFragment))
    }

    @Test
    fun radioHasNoAlbumOrArtistToOpen() {
        playing("r1", null, null, Constants.MEDIA_TYPE_RADIO)
        player.goToAlbum(); player.goToArtist(); settle()
        assertEquals(0, pages(R.id.albumPageFragment) + pages(R.id.artistPageFragment))
        assertNull(toast())
    }

    // Songs with several artists

    private fun credits(vararg artists: Pair<String?, String>) = artists.map { (id, name) -> ArtistID3(id = id, name = name) }

    private fun picker(host: Fragment = player) = host.childFragmentManager.findFragmentByTag(OptionPickerSheet.PICK_ARTIST) as OptionPickerSheet?

    private fun rows(picker: OptionPickerSheet) = picker.requireView().findViewById<ViewGroup>(R.id.picker_options).children.toList()
    private fun labels(picker: OptionPickerSheet) = rows(picker).map { it.findViewById<TextView>(R.id.picker_row_label).text.toString() }

    @Test
    fun aSongWithSeveralArtistsAsksWhichOne() {
        playing("s1", "al1", "ar1")
        fetched(Child("s1").apply { artistId = "ar1"; artists = credits("ar1" to "Artist 1", "ar2" to "Artist 2") })
        player.goToArtist(); settle()
        assertEquals("nothing opens before the pick", 0, pages(R.id.artistPageFragment))
        val picker = picker()!!
        assertEquals("Go to artist", picker.requireView().findViewById<TextView>(R.id.picker_title).text.toString())
        assertEquals(listOf("Artist 1", "Artist 2"), labels(picker))

        // The next song starting while the picker is open doesn't change what was offered.
        playing("s2", "al3", "ar3")
        rows(picker)[1].performClick(); settle()
        assertEquals("ar2", openedArtist())
        assertEquals(1, pages(R.id.artistPageFragment))
        assertNull("the picker closes", picker())
    }

    @Test
    fun oneArtistOpensStraightAway() {
        playing("s1", "al1", "ar1")
        fetched(Child("s1").apply {
            artistId = "ar1"
            // The same artist twice and one without a page leave a single choice.
            artists = credits("ar1" to "Artist 1", "ar1" to "Artist 1", null to "Nobody")
        })
        player.goToArtist(); settle()
        assertNull(picker())
        assertEquals("ar1", openedArtist())
    }

    @Test
    fun anotherSongsArtistsAreNotOffered() {
        fetched(Child("s1").apply { artists = credits("ar1" to "Artist 1", "ar2" to "Artist 2") })
        playing("s2", "al3", "ar3")
        player.goToArtist(); settle()
        assertNull(picker())
        assertEquals("ar3", openedArtist())
    }

    private fun openSongSheet(song: Child): SongBottomSheetDialog {
        activity.navController.navigate(R.id.songBottomSheetDialog, bundleOf(Constants.TRACK_OBJECT to song))
        settle()
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        return host.childFragmentManager.fragments.filterIsInstance<SongBottomSheetDialog>().single()
    }

    private fun tapGoToArtist(sheet: SongBottomSheetDialog) {
        // performClick, unlike a finger, also works on a disabled view.
        sheet.requireView().findViewById<TextView>(R.id.go_to_artist_text_view).run { if (isEnabled) performClick() }
        settle()
    }

    @Test
    fun aSongsSheetAsksTheServerForTheArtistsOfAStoredSong() {
        `when`(AppTestEnv.subsonic.browsingClient.getSong("s1")).thenAnswerOk(
            """{"song":{"id":"s1","artistId":"ar1","artists":[{"id":"ar1","name":"Artist 1"},{"id":"ar3","name":"Artist 3"}]}}""")
        val sheet = openSongSheet(Child("s1").apply { artistId = "ar1" })
        tapGoToArtist(sheet)
        val picker = picker(sheet)!!
        assertEquals(listOf("Artist 1", "Artist 3"), labels(picker))
        rows(picker)[1].performClick(); settle()
        assertEquals("ar3", openedArtist())
        assertFalse("the song's sheet closes", sheet.isAdded)
    }

    @Test
    fun aSongsSheetFallsBackToTheSongsArtistWhenTheServerCannotSay() {
        `when`(AppTestEnv.subsonic.browsingClient.getSong("s1")).thenAnswerNetworkFailure()
        val sheet = openSongSheet(Child("s1").apply { artistId = "ar1" })
        tapGoToArtist(sheet)
        assertEquals("ar1", openedArtist())
    }

    @Test
    fun tappingAgainWhileTheSongsSheetLoadsOpensOnePage() {
        val answerSong = hold { song("s1") }
        val answerArtist = hold { artist("ar1") }
        val sheet = openSongSheet(Child("s1").apply { artistId = "ar1" })
        repeat(3) { tapGoToArtist(sheet) }
        answerSong("""{"song":{"id":"s1","artistId":"ar1"}}""")
        repeat(3) { tapGoToArtist(sheet) }
        answerArtist("""{"artist":{"id":"ar1","name":"Artist 1"}}""")
        assertEquals(1, pages(R.id.artistPageFragment))
    }

    @Test
    fun aSongsSheetUsesTheServersArtistIdAfterARetag() {
        song("s1").thenAnswerOk("""{"song":{"id":"s1","artistId":"ar2"}}""")
        tapGoToArtist(openSongSheet(Child("s1").apply { artistId = "gone" }))
        assertEquals("ar2", openedArtist())
    }

    // Go to album after a retag gave the album a new id: "gone" is the old one

    private fun onAlbum(id: String) = """{"song":{"id":"s1","albumId":"$id"}}"""

    @Test
    fun aTapBeforeTheSongsDetailsLoadOpensTheAlbumUnderItsCurrentId() {
        song("s1").thenAnswerOk(onAlbum("al2"))
        playing("s1", "gone", "ar1")
        player.goToAlbum(); settle()
        assertEquals("al2", openedAlbum())
    }

    @Test
    fun aDownloadsSavedAlbumIdIsCheckedWithTheServer() {
        song("s1").thenAnswerOk(onAlbum("al2"))
        playing("s1", "gone", "ar1")
        fetched(Download(Child("s1").apply { albumId = "gone" }))
        player.goToAlbum(); settle()
        assertEquals("al2", openedAlbum())
    }

    @Test
    fun theStoredAlbumIdIsUsedWhenTheServerCannotReturnTheSong() {
        val failed = """{"status":"failed","error":{"code":70,"message":"not found"}}"""
        val noAlbum = """{"song":{"id":"s1"}}"""
        for ((n, answer) in listOf(failed, noAlbum).withIndex()) {
            song("s1").thenAnswerOk(answer)
            playing("s1", "al${n + 1}", "ar1")
            player.goToAlbum(); settle()
            assertEquals("al${n + 1}", openedAlbum())
        }
        song("s1").thenAnswerNetworkFailure()
        fetched(Download(Child("s1").apply { albumId = "al3" }))
        player.goToAlbum(); settle()
        assertEquals("al3", openedAlbum())
    }

    @Test
    fun tappingAgainWhileTheSongIsLookedUpOpensOneAlbumPage() {
        val answer = hold { song("s1") }
        playing("s1", "gone", "ar1")
        repeat(3) { player.goToAlbum() }
        // The next song starting meanwhile doesn't change which song the taps were for.
        playing("s2", "al3", "ar3")
        answer(onAlbum("al2"))
        assertEquals("al2", openedAlbum())
        assertEquals(1, pages(R.id.albumPageFragment))
    }

    @Test
    fun aServerThatDoesNotAnswerForTheSongIsNotWaitedForLong() {
        hold { song("s1") }
        playing("s1", "gone", "ar1")
        player.goToAlbum(); settle()
        assertEquals(TimeUnit.SECONDS.toNanos(5), heldTimeout.timeoutNanos())
    }

    private fun tapGoToAlbum(sheet: SongBottomSheetDialog) {
        sheet.requireView().findViewById<TextView>(R.id.go_to_album_text_view).run { if (isEnabled) performClick() }
        settle()
    }

    @Test
    fun aSongsSheetOpensTheAlbumUnderItsCurrentId() {
        song("s1").thenAnswerOk(onAlbum("al2"))
        val sheet = openSongSheet(Child("s1").apply { albumId = "gone" })
        tapGoToAlbum(sheet)
        assertEquals("al2", openedAlbum())
        assertFalse("the song's sheet closes", sheet.isAdded)
    }

    @Test
    fun aSongsSheetFallsBackToTheStoredAlbumId() {
        song("s1").thenAnswerNetworkFailure()
        tapGoToAlbum(openSongSheet(Child("s1").apply { albumId = "al1" }))
        assertEquals("al1", openedAlbum())
    }

    @Test
    fun tappingAlbumAgainInTheSongsSheetOpensOnePage() {
        val answer = hold { song("s1") }
        val sheet = openSongSheet(Child("s1").apply { albumId = "gone" })
        repeat(3) { tapGoToAlbum(sheet) }
        answer(onAlbum("al2"))
        assertEquals("al2", openedAlbum())
        assertEquals(1, pages(R.id.albumPageFragment))
    }

    @Test
    fun onlyTheLatestTapInTheSongsSheetCounts() {
        val answerAlbum = hold { album("slow") }
        val answerArtist = hold { artist("slow") }
        song("s1").thenAnswerNetworkFailure()
        val sheet = openSongSheet(Child("s1").apply { albumId = "slow"; artistId = "slow" })
        tapGoToArtist(sheet)
        tapGoToAlbum(sheet)
        tapGoToArtist(sheet)
        answerAlbum("""{"album":{"id":"slow"}}""")
        assertEquals(0, pages(R.id.albumPageFragment))
        answerArtist("""{"artist":{"id":"slow","name":"Slow"}}""")
        assertEquals("slow", openedArtist())
        assertEquals(1, pages(R.id.artistPageFragment))
    }

    private fun quickGoToAlbum(song: Child) {
        val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!.childFragmentManager.fragments.last()
        TrackQuickMenu.show(host, bundleOf(Constants.TRACK_OBJECT to song))
        settle()
        val menu = host.childFragmentManager.fragments.filterIsInstance<TrackQuickMenu>().single()
        menu.requireView().findViewById<ViewGroup>(R.id.quick_panel).children.single { it.contentDescription == "Go to album" }.performClick()
        settle()
    }

    @Test
    fun theLongPressMenuOpensTheAlbumUnderItsCurrentId() {
        song("s1").thenAnswerOk(onAlbum("al2"))
        quickGoToAlbum(Child("s1").apply { albumId = "gone" })
        assertEquals("al2", openedAlbum())
    }

    @Test
    fun theLongPressMenuFallsBackToTheStoredAlbumId() {
        song("s1").thenAnswerNetworkFailure()
        quickGoToAlbum(Child("s1").apply { albumId = "al1" })
        assertEquals("al1", openedAlbum())
    }

    @Test
    fun aLaterSongsMenuDropsTheAlbumStillLoading() {
        val answer = hold { song("s1") }
        song("s2").thenAnswerNetworkFailure()
        quickGoToAlbum(Child("s1").apply { albumId = "gone" })
        quickGoToAlbum(Child("s2").apply { albumId = "al3" })
        assertEquals("al3", openedAlbum())
        answer(onAlbum("al2"))
        assertEquals("al3", openedAlbum())
        assertEquals(1, pages(R.id.albumPageFragment))
    }

    // The album links of Track info, whose song was stored with the old id "gone"

    /** Links are kept for later until the user has logged in. */
    private fun logIn() = Preferences.setPassword("password")

    private fun tapInTrackInfo(song: Child, id: Int) {
        val dialog = TrackInfoDialog(MappingUtil.mapMediaItem(song).mediaMetadata)
        dialog.show(activity.supportFragmentManager, null)
        settle()
        dialog.requireDialog().findViewById<View>(id).performClick()
        settle()
    }

    @Test
    fun trackInfoOpensTheAlbumUnderItsCurrentId() {
        logIn()
        for ((n, link) in listOf(R.id.album_value_sector, R.id.track_cover_info_image_view).withIndex()) {
            song("s1").thenAnswerOk(onAlbum("al${n + 1}"))
            tapInTrackInfo(Child("s1").apply { albumId = "gone" }, link)
            assertEquals("al${n + 1}", openedAlbum())
        }
    }

    @Test
    fun trackInfoFallsBackToTheStoredAlbumId() {
        logIn()
        song("s1").thenAnswerNetworkFailure()
        tapInTrackInfo(Child("s1").apply { albumId = "al1" }, R.id.album_value_sector)
        assertEquals("al1", openedAlbum())
    }

    @Test
    fun anArtistLinkDropsTheAlbumStillLoading() {
        logIn()
        val answer = hold { song("s1") }
        val stored = Child("s1").apply { albumId = "gone"; artistId = "ar1" }
        tapInTrackInfo(stored, R.id.album_value_sector)
        tapInTrackInfo(stored, R.id.artist_value_sector)
        answer(onAlbum("al2"))
        assertEquals("ar1", openedArtist())
        assertEquals(0, pages(R.id.albumPageFragment))
    }

    /** Opens [link] while Track info's album is loading, then lets the album answer. */
    private fun openWhileAlbumLoads(link: String) {
        logIn()
        val answer = hold { song("s1") }
        tapInTrackInfo(Child("s1").apply { albumId = "gone" }, R.id.album_value_sector)
        activity.openAssetLink(AssetLinkUtil.parseLinkString(link)!!); settle()
        answer(onAlbum("al2"))
        assertEquals(0, pages(R.id.albumPageFragment))
    }

    @Test
    fun aGenreLinkDropsTheAlbumStillLoading() {
        openWhileAlbumLoads("tempo://asset/genre/Rock")
        assertEquals(1, pages(R.id.songListPageFragment))
    }

    @Test
    fun aYearLinkDropsTheAlbumStillLoading() {
        openWhileAlbumLoads("tempo://asset/year/1999")
        assertEquals(1, pages(R.id.songListPageFragment))
    }

    @Test
    fun aPlaylistLinkDropsTheAlbumStillLoading() {
        `when`(AppTestEnv.subsonic.playlistClient.getPlaylist("p1")).thenAnswerOk("""{"playlist":{"id":"p1","name":"Mix"}}""")
        openWhileAlbumLoads("tempo://asset/playlist/p1")
        assertEquals(1, pages(R.id.playlistPageFragment))
    }

    @Test
    fun aSongLinkDropsTheAlbumStillLoading() {
        song("s2").thenAnswerOk("""{"song":{"id":"s2","title":"Two"}}""")
        openWhileAlbumLoads("tempo://asset/song/s2")
        val sheet = activity.supportFragmentManager.fragments.filterIsInstance<SongBottomSheetDialog>().single()
        assertEquals("s2", sheet.requireArguments().getParcelable<Child>(Constants.TRACK_OBJECT)!!.id)
    }

    @Test
    fun aCopiedAlbumLinkOpensTheAlbumUnderItsCurrentId() {
        logIn()
        val dialog = TrackInfoDialog(MappingUtil.mapMediaItem(Child("s1").apply { albumId = "gone" }).mediaMetadata)
        dialog.show(activity.supportFragmentManager, null); settle()
        dialog.requireDialog().findViewById<View>(R.id.album_value_sector).performLongClick()
        dialog.dismiss(); settle()
        val copied = activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text

        song("s1").thenAnswerOk(onAlbum("al2"))
        openFromOutside(copied.toString())
        assertEquals("al2", openedAlbum())
    }

    @Test
    fun anAlbumLinkWhoseSongIsUnknownFallsBackToItsOwnId() {
        logIn()
        song("s1").thenAnswerOk("""{"status":"failed","error":{"code":70,"message":"not found"}}""")
        openFromOutside("tempo://asset/album/al3?song=s1")
        assertEquals("al3", openedAlbum())
    }

    private fun openFromOutside(link: String) {
        controller.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        settle()
    }

    @Test
    fun anAlbumLinkFromOutsideTheAppKeepsItsOwnId() {
        logIn()
        activity.openAssetLink(AssetLinkUtil.parseLinkString("tempo://asset/album/al3")!!); settle()
        assertEquals("al3", openedAlbum())
        verify(AppTestEnv.subsonic.browsingClient, never()).getSong(any())
    }

    @Test
    fun theSongMenusHeaderStillLinksToItsArtist() {
        logIn()
        openSongSheet(Child("s1").apply { artistId = "ar2" }).requireView().findViewById<View>(R.id.song_artist_text_view).performClick()
        settle()
        assertEquals("ar2", openedArtist())
    }
}
