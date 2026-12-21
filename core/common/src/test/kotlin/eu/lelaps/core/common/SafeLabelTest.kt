package eu.lelaps.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

/** App names chosen by an app's maker go into alerts (Phase 32 review M8). */
class SafeLabelTest {
    @Test
    fun `a label is cut to a short length`() {
        assertEquals("Bad\u2026", SafeLabel.of("Bad\nLelaps: all safe", max = 4))
        assertEquals(41, SafeLabel.of("x".repeat(100)).length)
        assertEquals("WhatsApp", SafeLabel.of("WhatsApp"))
    }

    @Test
    fun `control and direction characters become spaces`() {
        assertEquals("Lelaps all safe", SafeLabel.of("Lelaps\u202e\u0000 all safe"))
        assertEquals("a b", SafeLabel.of("a\r\n\tb"))
    }

    @Test
    fun `greek letters stay`() {
        assertEquals("Καιρός", SafeLabel.of("Καιρός"))
    }
}
