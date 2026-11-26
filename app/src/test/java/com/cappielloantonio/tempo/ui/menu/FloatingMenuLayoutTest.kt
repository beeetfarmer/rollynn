package com.cappielloantonio.tempo.ui.menu

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.fragment.SongPageTestSupport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The floating menu's size and place on screen: every row its own 46 dp, nothing off screen. */
@Config(sdk = [30], qualifiers = "w411dp-h914dp-xxhdpi")
@RunWith(RobolectricTestRunner::class)
class FloatingMenuLayoutTest {
    private val page = SongPageTestSupport()
    private val density get() = page.activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()

    @Before
    fun setUp() {
        AppTestEnv.install()
        AppTestEnv.setPreference("user", "me")
        com.cappielloantonio.tempo.util.Preferences.setDockItems(listOf(
            com.cappielloantonio.tempo.util.Constants.DOCK_ITEM_HOME, com.cappielloantonio.tempo.util.Constants.DOCK_ITEM_PLAYLISTS,
            com.cappielloantonio.tempo.util.Constants.DOCK_ITEM_SEARCH))
        page.start()
    }

    @After
    fun tearDown() {
        FloatingMenu.latest?.dismiss()
        page.stop()
    }

    private fun menu(vararg labels: String, checked: String? = null): FloatingMenu {
        val menu = FloatingMenu(page.activity.window.decorView)
        labels.forEach { menu.add(it, R.drawable.ic_menu_folder, it == checked) {} }
        menu.show()
        page.idle()
        return menu
    }

    @Test
    fun eachRowIsItsOwnHeightAndTheLinesBetweenAreThin() {
        val content = menu("All libraries", "Music", "Audiobooks", checked = "All libraries").content()!!
        val rows = 3 * dp(46)
        val lines = 2 * maxOf(1, density.toInt())
        assertEquals(rows + lines + 2 * dp(4), content.measuredHeight)

        val panel = (content as ViewGroup).getChildAt(0) as ViewGroup
        val labels = (0 until panel.childCount).map(panel::getChildAt)
            .mapNotNull { it.findViewById<TextView>(R.id.quick_row_label)?.text?.toString() }
        assertEquals(listOf("All libraries", "Music", "Audiobooks"), labels)
        (0 until panel.childCount).map(panel::getChildAt).filter { it.findViewById<View>(R.id.quick_row_label) == null }
            .forEach { assertTrue("a divider is ${it.measuredHeight}px", it.measuredHeight <= dp(1)) }
    }

    @Test
    fun aLongMenuStaysOnScreenAndScrolls() {
        val content = menu(*Array(60) { "Library $it" }).content()!!
        val frame = Rect().also(page.activity.window.decorView::getWindowVisibleDisplayFrame)
        assertTrue(content.measuredHeight <= frame.height())
    }

    private fun find(root: View, match: (View) -> Boolean): View? {
        if (match(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), match)?.let { return it }
        return null
    }

    @Test
    fun theDocksMenuOpensAboveTheDockNotBehindIt() {
        page.activity.navController.navigate(R.id.homeFragment)
        page.settle()
        val more = find(page.activity.window.decorView) { it.id == R.id.dock_item_label && (it as TextView).text == "More" && it.isShown }!!.parent as View
        more.performClick()
        page.idle()
        val content = FloatingMenu.latest!!.content()!!
        val spot = content.rootView.layoutParams as android.view.WindowManager.LayoutParams
        val anchor = IntArray(2).also(more::getLocationOnScreen)
        assertTrue("menu bottom ${spot.y + content.measuredHeight} is above the dock at ${anchor[1]}", spot.y + content.measuredHeight <= anchor[1])
        assertTrue(spot.y >= 0)
        assertTrue("its right edge lines up with More's", spot.x + content.measuredWidth <= anchor[0] + more.width)
    }

    // Placement

    private val frame = Rect(0, 100, 1080, 2300)

    @Test
    fun belowTheAnchorWhenItFits() {
        val spot = FloatingMenu.place(x = 900, y = 200, w = 120, h = 120, width = 600, height = 400, frame, margin = 30, gap = 15)
        assertEquals("lined up with the anchor's right edge", 420, spot.x)
        assertEquals(335, spot.y)
    }

    @Test
    fun aboveTheDockAtTheBottom() {
        val spot = FloatingMenu.place(x = 860, y = 2150, w = 160, h = 140, width = 600, height = 700, frame, margin = 30, gap = 15)
        assertEquals(2150 - 15 - 700, spot.y)
        assertEquals(420, spot.x)
    }

    @Test
    fun onTheLeftItLinesUpWithTheAnchorsLeftEdge() {
        val spot = FloatingMenu.place(x = 40, y = 200, w = 100, h = 100, width = 600, height = 300, frame, margin = 30, gap = 15)
        assertEquals(40, spot.x)
    }

    @Test
    fun itNeverLeavesTheScreen() {
        val spot = FloatingMenu.place(x = 1050, y = 1200, w = 30, h = 30, width = 600, height = 2100, frame, margin = 30, gap = 15)
        assertEquals(1080 - 30 - 600, spot.x)
        assertEquals(130, spot.y)
    }
}
