package com.cappielloantonio.tempo.ui.activity

import android.content.ComponentName
import android.content.Context
import android.os.Looper
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.service.MediaService
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerNetworkFailure
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * On mobile data the server's first reply can take 15-20s. The quick 6s check failing mustn't
 * leave the app saying "unreachable" for the rest of the session while content loads anyway.
 */
// Dynamic colours crash Robolectric's theme code, and only exist from SDK 31.
@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
class ServerReachabilityTest {
    private var controller: ActivityController<MainActivity>? = null
    private val activity get() = controller!!.get()
    private val ping get() = AppTestEnv.subsonic.systemClient.ping()

    @Before
    fun setUp() {
        AppTestEnv.install()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, MediaService::class.java))
        // The Android keystore is missing under Robolectric, so a second file stands in for the encrypted store.
        AppTestEnv.setStatic(App::class.java, "encryptedPreferences", app.getSharedPreferences("fake_encrypted", Context.MODE_PRIVATE))
        // Answering schedules the playlist sync.
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Preferences.setServer("https://music.example")
        Preferences.setToken("token")
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        AppTestEnv.setStatic(App::class.java, "encryptedPreferences", null)
        AppTestEnv.uninstall()
    }

    private fun open() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        AppTestEnv.setOnline()
        idle()
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private val dialog get() = activity.supportFragmentManager.findFragmentByTag("ServerUnreachableDialog")

    @Test
    fun aSlowFirstReplyStillCountsAsReachable() {
        `when`(ping).thenAnswerNetworkFailure().thenAnswerOk("""{"status":"ok"}""")
        open()

        assertEquals(true, activity.serverReachable.value)
        assertFalse(NetworkUtil.isServerUnreachable())
        assertNull("no warning for a server that answered", dialog)
    }

    @Test
    fun aServerThatNeverAnswersIsReportedOnceBothTriesFail() {
        `when`(ping).thenAnswerNetworkFailure()
        open()

        assertEquals(false, activity.serverReachable.value)
        assertNotNull(dialog)
    }

    @Test
    fun itKeepsLookingAndClearsTheWarningWhenTheServerComesBack() {
        `when`(ping).thenAnswerNetworkFailure().thenAnswerNetworkFailure().thenAnswerOk("""{"status":"ok"}""")
        open()
        assertEquals(false, activity.serverReachable.value)

        idle(MainActivity.SERVER_RECHECK_MS)

        assertEquals(true, activity.serverReachable.value)
        assertFalse(NetworkUtil.isServerUnreachable())
        assertTrue("the warning goes", dialog == null || dialog!!.isRemoving || !dialog!!.isAdded)
    }

    @Test
    fun itStopsLookingWhileTheAppIsAway() {
        `when`(ping).thenAnswerNetworkFailure()
        open()
        controller!!.pause().stop()

        idle(MainActivity.SERVER_RECHECK_MS * 3)

        verify(AppTestEnv.subsonic.systemClient, times(2)).ping()
        controller!!.start().resume()
    }

    @Test
    fun aQuickReplyNeedsNoSecondTry() {
        `when`(ping).thenAnswerOk("""{"status":"ok"}""")
        open()

        assertEquals(true, activity.serverReachable.value)
        verify(AppTestEnv.subsonic.systemClient, times(1)).ping()
    }
}
