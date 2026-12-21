package eu.lelaps.feature.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PhoneHardeningTest {
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun `security update age in whole months`() {
        assertEquals(4, HealthRules.patchMonths("2026-08-05", today))
        assertEquals(0, HealthRules.patchMonths("2026-12-01", today))
        assertEquals(13, HealthRules.patchMonths("2025-11-01", today))
    }

    @Test
    fun `no age for a missing, bad or future date`() {
        assertNull(HealthRules.patchMonths(null, today))
        assertNull(HealthRules.patchMonths("bad", today))
        assertNull(HealthRules.patchMonths("2027-01-01", today))
    }

    @Test
    fun `phones with the switch get the tip to turn 2G off`() {
        assertEquals(TwoGTip.CHECK, TwoGRules.tip(TwoGState.HAS_SWITCH, advancedProtection = false))
    }

    @Test
    fun `Advanced Protection turns 2G off itself`() {
        assertEquals(TwoGTip.OFF, TwoGRules.tip(TwoGState.HAS_SWITCH, advancedProtection = true))
    }

    @Test
    fun `phones without the switch or a mobile network get no row`() {
        assertEquals(TwoGTip.NONE, TwoGRules.tip(TwoGState.NO_SWITCH, advancedProtection = false))
        assertEquals(TwoGTip.NONE, TwoGRules.tip(TwoGState.NO_SWITCH, advancedProtection = true))
    }
}
