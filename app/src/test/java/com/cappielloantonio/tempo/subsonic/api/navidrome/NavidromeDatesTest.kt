package com.cappielloantonio.tempo.subsonic.api.navidrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Navidrome's play dates, which Home's timeline and "played 2 hr ago" read. */
@RunWith(RobolectricTestRunner::class)
class NavidromeDatesTest {
    private val client = NavidromeClient.getInstance()
    private val noonUtc = 1764244800000L // 2025-11-27T12:00:00Z

    @Test
    fun utcTimesWithAndWithoutFractions() {
        assertEquals(noonUtc, client.parseDate("2025-11-27T12:00:00Z")!!.time)
        assertEquals(noonUtc, client.parseDate("2025-11-27T12:00:00.123456789Z")!!.time)
        assertEquals(noonUtc, client.parseDate("2025-11-27T12:00:00")!!.time)
    }

    @Test
    fun offsetsAreTakenAway() {
        assertEquals(noonUtc, client.parseDate("2025-11-27T17:30:00+05:30")!!.time)
        assertEquals(noonUtc, client.parseDate("2025-11-27T07:00:00-0500")!!.time)
    }

    @Test
    fun neverPlayedAndJunkGiveNothing() {
        assertNull(client.parseDate(null))
        assertNull(client.parseDate(""))
        assertNull(client.parseDate("yesterday"))
        assertNull(client.parseDate("0001-01-01T00:00:00Z"))
    }
}
