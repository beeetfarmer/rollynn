package com.cappielloantonio.tempo.ui.fragment

import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.navigation.fragment.NavHostFragment
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.activity.MainActivity
import com.google.android.material.appbar.AppBarLayout
import org.junit.After
import org.junit.Assert.assertEquals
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

/** Library, Downloads and Settings headers scroll away with the content and come back on scrolling up, as on Home. */
// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class TabHeaderScrollTest {
    private lateinit var controller: ActivityController<MainActivity>

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        // The Android keystore is missing under Robolectric, so a second file stands in for the encrypted store.
        AppTestEnv.setStatic(
            App::class.java,
            "encryptedPreferences",
            app.getSharedPreferences("fake_encrypted", Context.MODE_PRIVATE),
        )
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppTestEnv.setStatic(App::class.java, "encryptedPreferences", null)
        AppTestEnv.uninstall()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(destination: Int): View {
        controller.get().navController.navigate(destination)
        idle()
        val host = controller.get().supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return host.childFragmentManager.primaryNavigationFragment!!.requireView()
    }

    private fun assertScrollsAway(header: View, name: String) {
        assertTrue("$name sits in an app bar", header.parent is AppBarLayout)
        val flags = (header.layoutParams as AppBarLayout.LayoutParams).scrollFlags
        val expected = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
            AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
            AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
        assertEquals("$name scroll flags", expected, flags and expected)
    }

    /** The view that scrolls under the app bar, so its scrolling moves the header. */
    private fun assertScrollingSibling(appBar: AppBarLayout) {
        val parent = appBar.parent as CoordinatorLayout
        val scrolling = (0 until parent.childCount).map { parent.getChildAt(it) }.filter {
            (it.layoutParams as CoordinatorLayout.LayoutParams).behavior is AppBarLayout.ScrollingViewBehavior
        }
        assertEquals("one view scrolls under the header", 1, scrolling.size)
    }

    @Test
    fun libraryTitleScrollsAway() {
        val title = open(R.id.libraryFragment).findViewById<View>(R.id.toolbar_title)

        assertScrollsAway(title, "title")
        assertScrollingSibling(title.parent as AppBarLayout)
    }

    @Test
    fun downloadsHeaderScrollsAway() {
        val root = open(R.id.downloadFragment)
        // Title, Collections | Songs and each half's controls move as one block.
        val header = root.findViewById<View>(R.id.download_title).parent.parent as View

        assertScrollsAway(header, "header")
        assertTrue(root.findViewById<View>(R.id.download_songs_controls).parent === header)
        assertTrue(root.findViewById<View>(R.id.download_collections_controls).parent === header)
        assertScrollingSibling(header.parent as AppBarLayout)
        assertTrue(
            "the list passes its scrolling on",
            root.findViewById<View>(R.id.downloaded_recycler_view).isNestedScrollingEnabled,
        )
    }

    @Test
    fun settingsTitleAndChipsScrollAway() {
        val root = open(R.id.settingsFragment) as ViewGroup
        val appBar = (0 until root.childCount).map { root.getChildAt(it) }.single { it is AppBarLayout } as AppBarLayout

        assertEquals("title and chips", 2, appBar.childCount)
        assertScrollsAway(appBar.getChildAt(0), "title")
        assertScrollsAway(appBar.getChildAt(1), "chips")
        assertScrollingSibling(appBar)
    }
}
