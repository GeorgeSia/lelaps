package eu.lelaps.feature.dns.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 32 review M7: a web page can make the browser look up many listed servers. */
class SpywareAlertGateTest {
    private val hour = 60 * 60 * 1000L

    @Test
    fun `one alert per app and server a day`() {
        val gate = SpywareAlertGate()
        assertTrue(gate.allow("chrome|c2.spy.test", 0))
        assertFalse(gate.allow("chrome|c2.spy.test", hour))
        assertTrue(gate.allow("chrome|c2.spy.test", 25 * hour))
    }

    @Test
    fun `at most three alerts an hour in all`() {
        val gate = SpywareAlertGate()
        assertTrue(gate.allow("a", 0))
        assertTrue(gate.allow("b", 1))
        assertTrue(gate.allow("c", 2))
        assertFalse(gate.allow("d", 3))
        assertTrue(gate.allow("d", hour + 1))
    }

    @Test
    fun `a held alert is not counted as given`() {
        val gate = SpywareAlertGate()
        repeat(3) { gate.allow("k$it", 0) }
        assertFalse(gate.allow("late", 10))
        // Not marked as alerted: it may still alert once the hour is over.
        assertTrue(gate.allow("late", hour + 10))
    }
}
