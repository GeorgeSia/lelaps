package eu.lelaps.feature.dns.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 32 review M7 and security check L1: a web page can make the browser look up many listed names. */
class AlertGateTest {
    private val hour = 60 * 60 * 1000L

    @Test
    fun `one alert per app and server a day`() {
        val gate = AlertGate()
        assertTrue(gate.allow("chrome|c2.spy.test", 0))
        assertFalse(gate.allow("chrome|c2.spy.test", hour))
        assertTrue(gate.allow("chrome|c2.spy.test", 25 * hour))
    }

    @Test
    fun `at most three alerts an hour in all`() {
        val gate = AlertGate()
        assertTrue(gate.allow("a", 0))
        assertTrue(gate.allow("b", 1))
        assertTrue(gate.allow("c", 2))
        assertFalse(gate.allow("d", 3))
        assertTrue(gate.allow("d", hour + 1))
    }

    @Test
    fun `a held alert is not counted as given`() {
        val gate = AlertGate()
        repeat(3) { gate.allow("k$it", 0) }
        assertFalse(gate.allow("late", 10))
        // Not marked as alerted: it may still alert once the hour is over.
        assertTrue(gate.allow("late", hour + 10))
    }

    @Test
    fun `a shorter wait per key for stopped links`() {
        val gate = AlertGate(everyMs = 60_000, maxPerHour = 10)
        assertTrue(gate.allow("evil.top", 0))
        assertFalse(gate.allow("evil.top", 30_000))
        assertTrue(gate.allow("evil.top", 61_000))
    }

    @Test
    fun `new report rows stop at the daily cap and start again the next day`() {
        val rows = StatRows(maxPerDay = 3)
        assertEquals(listOf(true, true, true, false), (1..4).map { rows.admit(20261222, "k$it") })
        // Rows already kept still count.
        assertTrue(rows.admit(20261222, "k1"))
        assertTrue(rows.admit(20261223, "k4"))
    }
}
