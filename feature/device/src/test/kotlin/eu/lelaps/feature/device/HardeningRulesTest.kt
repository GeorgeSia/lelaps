package eu.lelaps.feature.device

import org.junit.Assert.assertEquals
import org.junit.Test

class HardeningRulesTest {
    @Test
    fun `Advanced Protection on is shown as on`() {
        assertEquals(HardeningTip.AP_ON, HardeningRules.tip(available = true, on = true, samsung = false))
        assertEquals(HardeningTip.AP_ON, HardeningRules.tip(available = true, on = true, samsung = true))
    }

    @Test
    fun `Advanced Protection off is suggested where Android offers it`() {
        assertEquals(HardeningTip.AP_OFF, HardeningRules.tip(available = true, on = false, samsung = false))
    }

    @Test
    fun `Samsung phones get the Auto Blocker tip`() {
        // Samsung offers its own Auto Blocker instead of Android's switch.
        assertEquals(HardeningTip.AUTO_BLOCKER, HardeningRules.tip(available = true, on = false, samsung = true))
        assertEquals(HardeningTip.AUTO_BLOCKER, HardeningRules.tip(available = false, on = false, samsung = true))
    }

    @Test
    fun `older phones get no tip`() {
        assertEquals(HardeningTip.NONE, HardeningRules.tip(available = false, on = false, samsung = false))
    }
}
