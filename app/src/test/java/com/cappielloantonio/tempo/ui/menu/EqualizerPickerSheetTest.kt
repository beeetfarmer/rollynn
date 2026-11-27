package com.cappielloantonio.tempo.ui.menu

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.EqualizerPreset
import com.cappielloantonio.tempo.service.BaseMediaService
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.cappielloantonio.tempo.ui.dialog.EqualizerPresetPickerDialog
import com.cappielloantonio.tempo.util.Preferences
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The player's equaliser picker, drawn as the same sheet as the sleep timer and speed pickers. */
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class EqualizerPickerSheetTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private var edited = 0

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        // Two device presets, as a live session would have cached them, and one of the user's own.
        Preferences.setEqualizerCapabilitiesJson(
            """{"bands":2,"levelRange":[-1500,1500],"centerFreqs":[60,14000],
               "devicePresets":[{"name":"Rock","devicePresetIndex":0,"bandLevels":[300,200]},{"name":"Jazz","devicePresetIndex":1,"bandLevels":[100,0]}]}""",
        )
        Preferences.setCustomEqualizerPresets(listOf(EqualizerPreset.custom("Car", shortArrayOf(500, -200))))
        Preferences.setEqualizerEnabled(false)
        Preferences.setEqualizerAutoByGenre(false)
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.uninstall()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(): EqualizerPresetPickerDialog {
        val sheet = EqualizerPresetPickerDialog()
        sheet.editListener = EqualizerPresetPickerDialog.OnEditPresetsListener { edited++ }
        sheet.show(activity.supportFragmentManager, "eq")
        idle()
        return sheet
    }

    private fun cards(sheet: EqualizerPresetPickerDialog): List<ViewGroup> {
        val found = ArrayList<ViewGroup>()
        fun walk(v: View) {
            if (v.id == R.id.picker_options) found += v as ViewGroup
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(sheet.requireView())
        return found
    }

    private fun rows(card: ViewGroup) = (0 until card.childCount).map(card::getChildAt)
    private fun label(row: View) = row.findViewById<TextView>(R.id.picker_row_label).text.toString()
    private fun ticked(sheet: EqualizerPresetPickerDialog) =
        rows(cards(sheet)[0]).filter { it.findViewById<View>(R.id.picker_row_check).visibility == View.VISIBLE }.map(::label)

    private fun pick(sheet: EqualizerPresetPickerDialog, name: String) {
        rows(cards(sheet)[0]).single { label(it) == name }.performClick()
        idle()
    }

    private fun applied() = shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.count { it.action == BaseMediaService.ACTION_APPLY_EQUALIZER }

    @Test
    fun itIsABottomSheetTitledWithEveryChoiceInACard() {
        val sheet = open()
        assertTrue(sheet is BottomSheetDialogFragment)
        assertEquals("Equalizer preset", sheet.requireView().findViewById<TextView>(R.id.picker_title).text.toString())
        assertEquals(listOf("Off", "Auto (by genre)", "Rock", "Jazz", "Car"), rows(cards(sheet)[0]).map(::label))
        assertEquals("the equaliser is off", listOf("Off"), ticked(sheet))
    }

    @Test
    fun editPresetsSitsInItsOwnCardWithAChevron() {
        val sheet = open()
        val edit = rows(cards(sheet)[1]).single()
        assertEquals("Edit presets", label(edit))
        assertEquals(View.VISIBLE, edit.findViewById<View>(R.id.picker_row_check).visibility)
        edit.performClick()
        idle()
        assertEquals(1, edited)
        assertFalse(sheet.isAdded)
    }

    @Test
    fun pickingAPresetTurnsTheEqualiserOnAppliesItAndCloses() {
        val sheet = open()
        pick(sheet, "Jazz")
        assertTrue(Preferences.isEqualizerEnabled())
        assertFalse(Preferences.isEqualizerAutoByGenre())
        assertEquals(EqualizerPreset("Jazz", 1).id(), Preferences.getActiveEqualizerPresetId())
        assertEquals(1, applied())
        assertFalse(sheet.isAdded)
        assertEquals("reopened, the pick is ticked", listOf("Jazz"), ticked(open()))
    }

    @Test
    fun autoAndOffAreRemembered() {
        pick(open(), "Auto (by genre)")
        assertTrue(Preferences.isEqualizerEnabled())
        assertTrue(Preferences.isEqualizerAutoByGenre())
        assertEquals(listOf("Auto (by genre)"), ticked(open()))
        pick(open(), "Off")
        assertFalse(Preferences.isEqualizerEnabled())
        assertEquals(listOf("Off"), ticked(open()))
    }

    @Test
    fun theTickedRowIsReadOutAsSelected() {
        Preferences.setEqualizerEnabled(true)
        Preferences.setActiveEqualizerPresetId(EqualizerPreset.custom("Car", shortArrayOf(0, 0)).id())
        val car = rows(cards(open())[0]).single { label(it) == "Car" }
        assertEquals("Car, selected", car.contentDescription.toString())
    }

    @Test
    fun anActivePresetThatWasDeletedFallsBackToOff() {
        Preferences.setEqualizerEnabled(true)
        Preferences.setActiveEqualizerPresetId("custom:Gone")
        assertEquals(0, EqualizerPresetPickerDialog.selected(EqualizerPresetPickerDialog.presets()))
    }
}
