package com.cappielloantonio.tempo.testutil

import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.subsonic.Subsonic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mockingDetails
import org.robolectric.RobolectricTestRunner

/** Threads that outlive a test, or run beside it, must not change which server client it gets. */
@RunWith(RobolectricTestRunner::class)
class AppTestEnvTest {
    @Test
    fun aThreadLeftOverFromATestDoesNotMakeARealClient() {
        AppTestEnv.install()
        AppTestEnv.uninstall()
        assertSame(AppTestEnv.subsonic, App.getSubsonicClientInstance(false))
    }

    @Test
    fun everyClientIsRecordedBeforeOtherThreadsAskForThem() {
        AppTestEnv.install()
        val recorded = mockingDetails(AppTestEnv.subsonic).stubbings.map { it.invocation.method.name }.toSet()
        val clients = Subsonic::class.java.methods.map { it.name }.filter { it.endsWith("Client") }.toSet()
        assertTrue(clients.size > 10)
        assertEquals(emptySet<String>(), clients + "getParams" - recorded)
        AppTestEnv.uninstall()
    }
}
