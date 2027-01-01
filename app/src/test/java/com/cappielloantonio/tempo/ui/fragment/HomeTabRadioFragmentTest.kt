package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerHttpError
import com.cappielloantonio.tempo.testutil.thenAnswerNetworkFailure
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.dialog.RadioEditorDialog
import com.cappielloantonio.tempo.ui.menu.OptionsSheet
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.mock.Calls

// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class HomeTabRadioFragmentTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        Preferences.setDockItems(listOf(Constants.DOCK_ITEM_HOME, Constants.DOCK_ITEM_PLAYLISTS, Constants.DOCK_ITEM_SEARCH))
        Preferences.setServerId("home")
        // Logged in, so the app starts on Home.
        Preferences.setPassword("secret")
        serverHas(STATIONS)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private val request get() = `when`(AppTestEnv.subsonic.internetRadioClient.internetRadioStations)

    private fun serverHas(stations: String) {
        request.thenAnswerOk(body(stations))
    }

    private fun body(stations: String) = """{"status":"ok","internetRadioStations":{$stations}}"""

    /** Leaves each request waiting for the test to answer it. */
    private fun holdRequests(): List<Callback<ApiResponse>> {
        val waiting = mutableListOf<Callback<ApiResponse>>()
        request.thenAnswer {
            object : Call<ApiResponse> by Calls.response(AppTestEnv.apiResponse("{}")) {
                override fun enqueue(callback: Callback<ApiResponse>) { waiting += callback }
            }
        }
        return waiting
    }

    private fun Callback<ApiResponse>.answer(stations: String) {
        onResponse(Calls.response(AppTestEnv.apiResponse("{}")), Response.success(AppTestEnv.apiResponse(body(stations))))
        settle()
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        AppTestEnv.settle()
    }

    private fun open() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        AppTestEnv.setOnline()
        NetworkUtil.setServerReachable(true)
        openTab()
    }

    private fun openTab() {
        val pager = activity.findViewById<ViewPager2>(R.id.homeViewPager)
        pager.setCurrentItem(pager.adapter!!.itemCount - 1, false)
        settle()
    }

    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun shows(id: Int) = view<View>(id).visibility == View.VISIBLE

    /** The rows, each pinned one marked with a star. */
    private fun rows(): List<String> {
        val list = view<RecyclerView>(R.id.internet_radio_station_recycler_view)
        return (0 until list.adapter!!.itemCount).map {
            val row = holder(it).itemView
            val pinned = row.findViewById<View>(R.id.internet_radio_station_pin_icon).visibility == View.VISIBLE
            (if (pinned) "*" else "") + row.findViewById<TextView>(R.id.internet_radio_station_title_text_view).text
        }
    }

    private fun holder(position: Int): RecyclerView.ViewHolder {
        val list = view<RecyclerView>(R.id.internet_radio_station_recycler_view)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 5000)
        return list.findViewHolderForAdapterPosition(position)!!
    }

    private fun find(text: String) {
        view<EditText>(R.id.radio_find).setText(text)
        settle()
    }

    private fun refresh() {
        view<View>(R.id.internet_radio_station_title_text_view).performLongClick()
        settle()
    }

    private fun menu(name: String): OptionsSheet {
        holder(rows().indexOfFirst { it.removePrefix("*") == name }).itemView
            .findViewById<View>(R.id.internet_radio_station_more_button).performClick()
        return OptionsSheet.latest!!
    }

    private fun choose(name: String, option: String) {
        menu(name).click(option)
        settle()
    }

    private fun editor() = activity.supportFragmentManager.fragments.filterIsInstance<RadioEditorDialog>().singleOrNull()

    private fun onlyShows(id: Int?) = assertEquals(
        listOfNotNull(id),
        listOf(R.id.home_radio_station_sector, R.id.empty_radio_station_layout, R.id.radio_no_matches, R.id.radio_load_failed).filter(::shows),
    )

    // Search

    @Test
    fun theStationsShowInTheServersOrder() {
        open()
        assertEquals(listOf("Zeta Jazz", "Café del Mar", "Alpha News"), rows())
        onlyShows(R.id.home_radio_station_sector)
        assertFalse(shows(R.id.radio_find_clear))
    }

    @Test
    fun searchingFindsPartOfANameIgnoringCaseAccentsAndSpacesAround() {
        open()
        find(" CAFE ")
        assertEquals(listOf("Café del Mar"), rows())
        find("a")
        assertEquals(3, rows().size)
        find("é")
        assertEquals("an accent typed finds a plain letter too", listOf("Zeta Jazz", "Café del Mar", "Alpha News"), rows())
    }

    @Test
    fun searchingLooksAtTheNameNotTheAddress() {
        open()
        find("http")
        assertEquals(emptyList<String>(), rows())
    }

    @Test
    fun aSearchWithNoMatchSaysSoAndNotThatThereAreNoStations() {
        open()
        find("zzz")
        onlyShows(R.id.radio_no_matches)
        assertEquals("No matches", view<TextView>(R.id.radio_no_matches).text.toString())
    }

    @Test
    fun theClearButtonShowsWhileThereIsTextAndBringsEveryStationBack() {
        open()
        find("zzz")
        assertTrue(shows(R.id.radio_find_clear))

        view<View>(R.id.radio_find_clear).performClick()
        settle()

        assertEquals("", view<EditText>(R.id.radio_find).text.toString())
        assertFalse(shows(R.id.radio_find_clear))
        onlyShows(R.id.home_radio_station_sector)
        assertEquals(3, rows().size)
    }

    @Test
    fun refreshingKeepsTheSearch() {
        open()
        find("news")
        serverHas(""""internetRadioStation":[{"id":"1","name":"Zeta Jazz"},{"id":"3","name":"Alpha News"},{"id":"4","name":"World News"}]""")
        refresh()
        assertEquals("news", view<EditText>(R.id.radio_find).text.toString())
        assertEquals(listOf("Alpha News", "World News"), rows())
    }

    @Test
    fun recreatingTheScreenKeepsTheSearchAndTheListFiltered() {
        open()
        find("news")
        controller.recreate()
        settle()
        assertEquals("news", view<EditText>(R.id.radio_find).text.toString())
        assertEquals(listOf("Alpha News"), rows())
        assertTrue(shows(R.id.radio_find_clear))
    }

    // Loading, empty and failed

    @Test
    fun nothingIsSaidAboutTheStationsWhileTheyLoad() {
        val waiting = holdRequests()
        open()
        onlyShows(null)
        find("zzz")
        onlyShows(null)

        waiting.last().answer(STATIONS)

        onlyShows(R.id.radio_no_matches)
    }

    @Test
    fun aServerWithoutStationsShowsTheEmptyMessageEvenWhileSearching() {
        serverHas("")
        open()
        onlyShows(R.id.empty_radio_station_layout)
        find("zzz")
        onlyShows(R.id.empty_radio_station_layout)
    }

    @Test
    fun theListStaysWhileItRefreshes() {
        open()
        val waiting = holdRequests()
        refresh()
        onlyShows(R.id.home_radio_station_sector)
        assertEquals(3, rows().size)

        waiting.last().answer(""""internetRadioStation":[{"id":"1","name":"Zeta Jazz"}]""")
        assertEquals(listOf("Zeta Jazz"), rows())

        refresh()
        waiting.last().answer("")
        onlyShows(R.id.empty_radio_station_layout)
    }

    @Test
    fun aFailedRefreshKeepsTheStations() {
        open()
        request.thenAnswerNetworkFailure()
        refresh()
        assertEquals(3, rows().size)
        request.thenAnswerHttpError()
        refresh()
        assertEquals(3, rows().size)
        request.thenAnswerOk("""{"status":"failed","error":{"code":0,"message":"no"}}""")
        refresh()
        assertEquals(3, rows().size)
    }

    @Test
    fun aFailedFirstLoadSaysSoWithoutOfferingToHideTheSection() {
        request.thenAnswerNetworkFailure()
        open()
        onlyShows(R.id.radio_load_failed)
        find("zzz")
        onlyShows(R.id.radio_load_failed)
    }

    @Test
    fun retryLoadsTheStationsAfterAFailure() {
        request.thenAnswerHttpError()
        open()
        onlyShows(R.id.radio_load_failed)

        serverHas(STATIONS)
        view<View>(R.id.radio_retry).performClick()
        settle()

        onlyShows(R.id.home_radio_station_sector)
        assertEquals(3, rows().size)
    }

    // Adding

    @Test
    fun thePlusButtonIsLabelledAndOpensTheEditor() {
        open()
        val add = view<View>(R.id.radio_add_button)
        assertEquals("Add a new radio", add.contentDescription)
        assertNull(editor())
        add.performClick()
        settle()
        assertNull("a new station, not one to edit", editor()!!.arguments)
    }

    @Test
    fun thePlusButtonIsThereWithoutStations() {
        serverHas("")
        open()
        assertTrue(view<View>(R.id.radio_add_button).isShown)
        view<View>(R.id.radio_add_button).performClick()
        settle()
        assertTrue(editor() != null)
    }

    // Saving in the editor

    private val radioClient get() = AppTestEnv.subsonic.internetRadioClient

    /** The server's reply to a save or delete, held back until the test gives it. */
    private inner class Reply : Call<ApiResponse> by Calls.response(AppTestEnv.apiResponse("{}")) {
        private lateinit var callback: Callback<ApiResponse>
        override fun enqueue(callback: Callback<ApiResponse>) { this.callback = callback }

        fun arrives(json: String = """{"status":"ok"}""") {
            callback.onResponse(this, Response.success(AppTestEnv.apiResponse(json)))
            settle()
        }
    }

    private fun tapPlus() {
        view<View>(R.id.radio_add_button).performClick()
        settle()
    }

    private fun enter(id: Int, text: String) = editor()!!.dialog!!.findViewById<TextView>(id).setText(text)

    private fun fill(name: String, url: String) {
        enter(R.id.internet_radio_station_name_text_view, name)
        enter(R.id.internet_radio_station_stream_url_text_view, url)
    }

    private fun button(which: Int) = (editor()!!.dialog as AlertDialog).getButton(which)

    private fun press(which: Int) {
        button(which).performClick()
        settle()
    }

    private fun neverUpdated() = verify(radioClient, never()).updateInternetRadioStation(any(), any(), any(), any())

    @Test
    fun addingAfterOpeningEditAddsAndLeavesTheEditedStationAlone() {
        val added = Reply()
        `when`(radioClient.createInternetRadioStation("http://new/", "New", null)).thenReturn(added)
        open()
        choose("Alpha News", "Edit")
        press(AlertDialog.BUTTON_NEGATIVE)

        tapPlus()
        fill("New", "http://new/")
        press(AlertDialog.BUTTON_POSITIVE)

        verify(radioClient).createInternetRadioStation("http://new/", "New", null)
        neverUpdated()
    }

    @Test
    fun deleteInTheAddDialogDoesNotDeleteTheStationEditedBefore() {
        open()
        choose("Alpha News", "Edit")
        press(AlertDialog.BUTTON_NEGATIVE)

        tapPlus()
        press(AlertDialog.BUTTON_NEUTRAL)

        verify(radioClient, never()).deleteInternetRadioStation(any())
        assertNull(editor())
    }

    @Test
    fun theEditorOpensAgainAfterASave() {
        val saved = Reply()
        `when`(radioClient.updateInternetRadioStation("3", "http://news/", "Alpha News", null)).thenReturn(saved)
        open()
        choose("Alpha News", "Edit")
        press(AlertDialog.BUTTON_POSITIVE)
        saved.arrives()
        assertNull(editor())

        tapPlus()
        assertTrue("it stays open", editor() != null)
    }

    @Test
    fun anAddedStationShowsOnceTheServerHasIt() {
        val added = Reply()
        `when`(radioClient.createInternetRadioStation("http://new/", "New", null)).thenReturn(added)
        open()
        tapPlus()
        fill("New", "http://new/")
        press(AlertDialog.BUTTON_POSITIVE)
        assertFalse("a second tap can't add it twice", button(AlertDialog.BUTTON_POSITIVE).isEnabled)

        serverHas(""""internetRadioStation":[{"id":"4","name":"New","streamUrl":"http://new/"}]""")
        added.arrives()

        assertNull(editor())
        assertEquals(listOf("New"), rows())
    }

    @Test
    fun aDeletedStationLeavesTheList() {
        val deleted = Reply()
        `when`(radioClient.deleteInternetRadioStation("3")).thenReturn(deleted)
        open()
        choose("Alpha News", "Edit")
        press(AlertDialog.BUTTON_NEUTRAL)
        serverHas(""""internetRadioStation":[{"id":"1","name":"Zeta Jazz","streamUrl":"http://jazz/"}]""")
        deleted.arrives()

        assertNull(editor())
        assertEquals(listOf("Zeta Jazz"), rows())
    }

    @Test
    fun aFailedSaveKeepsWhatWasTypedToTryAgain() {
        val added = Reply()
        `when`(radioClient.createInternetRadioStation("http://new/", "New", null)).thenReturn(added)
        open()
        tapPlus()
        fill("New", "http://new/")
        press(AlertDialog.BUTTON_POSITIVE)
        added.arrives("""{"status":"failed","error":{"code":50,"message":"Not allowed"}}""")

        assertEquals("New", editor()!!.dialog!!.findViewById<TextView>(R.id.internet_radio_station_name_text_view).text.toString())
        assertTrue(button(AlertDialog.BUTTON_POSITIVE).isEnabled)
        assertEquals("Not allowed", ShadowToast.getTextOfLatestToast())
        assertEquals("said once", 1, ShadowToast.shownToastCount())
    }

    @Test
    fun theEditorCannotBeClosedWhileItWaitsForTheServer() {
        val saved = Reply()
        `when`(radioClient.updateInternetRadioStation("3", "http://news/", "Alpha News", null)).thenReturn(saved)
        open()
        choose("Alpha News", "Edit")
        assertTrue(editor()!!.isCancelable)
        press(AlertDialog.BUTTON_POSITIVE)
        assertFalse(editor()!!.isCancelable)
        assertFalse(button(AlertDialog.BUTTON_NEGATIVE).isEnabled)

        // Neither ok nor a proper error, which must still let go of the editor.
        saved.arrives("{}")

        assertTrue(editor()!!.isCancelable)
        press(AlertDialog.BUTTON_NEGATIVE)
        assertNull(editor())
    }

    @Test
    fun theEditorSurvivesBeingRecreatedAndStillRefreshesTheList() {
        val saved = Reply()
        `when`(radioClient.updateInternetRadioStation("3", "http://news/", "Renamed", null)).thenReturn(saved)
        open()
        choose("Alpha News", "Edit")
        enter(R.id.internet_radio_station_name_text_view, "Renamed")
        controller.recreate()
        settle()

        press(AlertDialog.BUTTON_POSITIVE)
        serverHas(""""internetRadioStation":[{"id":"3","name":"Renamed","streamUrl":"http://news/"}]""")
        saved.arrives()

        assertNull(editor())
        assertEquals(listOf("Renamed"), rows())
    }

    @Test
    fun anEditorRecreatedDuringASaveStaysLockedUntilTheAnswer() {
        val saved = Reply()
        `when`(radioClient.updateInternetRadioStation("3", "http://news/", "Alpha News", null)).thenReturn(saved)
        open()
        choose("Alpha News", "Edit")
        press(AlertDialog.BUTTON_POSITIVE)
        controller.recreate()
        settle()
        assertFalse(button(AlertDialog.BUTTON_POSITIVE).isEnabled)
        assertFalse(editor()!!.isCancelable)

        saved.arrives()
        assertNull(editor())
    }

    @Test
    fun aMissingNameIsPointedOutInTheOpenEditor() {
        open()
        tapPlus()
        press(AlertDialog.BUTTON_POSITIVE)

        val name = editor()!!.dialog!!.findViewById<TextView>(R.id.internet_radio_station_name_text_view)
        assertTrue(name.error != null)
        verify(radioClient, never()).createInternetRadioStation(any(), any(), any())
    }

    // The menu and pins

    @Test
    fun theMoreButtonAndALongPressOpenTheMenuNotTheEditor() {
        open()
        val row = holder(0).itemView
        assertEquals("More options for Zeta Jazz",
            row.findViewById<View>(R.id.internet_radio_station_more_button).contentDescription)
        val sheet = menu("Zeta Jazz")
        assertEquals(listOf("Pin", "Edit"), sheet.labels())
        assertEquals(R.drawable.ic_menu_pin, sheet.icon("Pin"))
        assertEquals("Zeta Jazz", sheet.view()!!.findViewById<TextView>(R.id.options_title).text.toString())
        sheet.dismiss()
        settle()
        assertNull(OptionsSheet.latest)

        holder(0).itemView.performLongClick()
        assertEquals(listOf("Pin", "Edit"), OptionsSheet.latest!!.labels())
        assertNull(editor())
    }

    @Test
    fun editStillOpensTheEditorForThatStation() {
        open()
        choose("Alpha News", "Edit")
        val name = editor()!!.dialog!!.findViewById<TextView>(R.id.internet_radio_station_name_text_view)
        assertEquals("Alpha News", name.text.toString())
    }

    @Test
    fun pinnedStationsComeFirstInTheServersOrderWithThePinIcon() {
        open()
        choose("Alpha News", "Pin")
        assertEquals(listOf("*Alpha News", "Zeta Jazz", "Café del Mar"), rows())
        choose("Café del Mar", "Pin")
        assertEquals(listOf("*Café del Mar", "*Alpha News", "Zeta Jazz"), rows())

        val pin = holder(0).itemView.findViewById<View>(R.id.internet_radio_station_pin_icon)
        assertEquals("pinned", pin.contentDescription)
    }

    @Test
    fun unpinningPutsTheStationBack() {
        Preferences.setRadioStationPinned("3", true)
        open()
        assertEquals(R.drawable.ic_menu_unpin, menu("Alpha News").icon("Unpin"))
        OptionsSheet.latest!!.click("Unpin")
        settle()
        assertEquals(listOf("Zeta Jazz", "Café del Mar", "Alpha News"), rows())
        assertEquals(emptySet<String>(), Preferences.getPinnedRadioStations())
    }

    @Test
    fun pinningCanBeUndone() {
        open()
        choose("Alpha News", "Pin")
        assertEquals("Alpha News pinned", view<TextView>(com.google.android.material.R.id.snackbar_text).text.toString())
        view<View>(com.google.android.material.R.id.snackbar_action).performClick()
        settle()
        assertEquals(listOf("Zeta Jazz", "Café del Mar", "Alpha News"), rows())
        assertEquals(emptySet<String>(), Preferences.getPinnedRadioStations())
    }

    @Test
    fun pinningDuringASearchKeepsTheSearch() {
        open()
        find("z")
        choose("Zeta Jazz", "Pin")
        assertEquals(listOf("*Zeta Jazz"), rows())
    }

    @Test
    fun aPinSurvivesEditingTheStation() {
        open()
        choose("Alpha News", "Pin")
        serverHas(""""internetRadioStation":[{"id":"1","name":"Zeta Jazz"},{"id":"3","name":"Renamed","streamUrl":"http://new/"}]""")
        refresh()
        assertEquals(listOf("*Renamed", "Zeta Jazz"), rows())
    }

    @Test
    fun aPinSurvivesAnEmptyOrFailedAnswer() {
        Preferences.setRadioStationPinned("3", true)
        request.thenAnswerNetworkFailure()
        open()
        serverHas("")
        refresh()
        serverHas(STATIONS)
        refresh()
        assertEquals(listOf("*Alpha News", "Zeta Jazz", "Café del Mar"), rows())
    }

    @Test
    fun aPinIsKeptWhenTheAppStartsAgain() {
        open()
        choose("Alpha News", "Pin")
        controller.pause().stop().destroy()
        open()
        assertEquals(listOf("*Alpha News", "Zeta Jazz", "Café del Mar"), rows())
    }

    @Test
    fun aPinBelongsToTheServerItWasMadeOn() {
        Preferences.setRadioStationPinned("3", true)
        Preferences.setServerId("other")
        Preferences.setRadioStationPinned("1", true)
        open()
        assertEquals(listOf("*Zeta Jazz", "Café del Mar", "Alpha News"), rows())
        Preferences.setServerId("home")
        assertEquals(setOf("3"), Preferences.getPinnedRadioStations())
    }

    private companion object {
        const val STATIONS = """"internetRadioStation":[
            {"id":"1","name":"Zeta Jazz","streamUrl":"http://jazz/"},
            {"id":"2","name":"Café del Mar","streamUrl":"http://cafe/"},
            {"id":"3","name":"Alpha News","streamUrl":"http://news/"}]"""
    }
}
