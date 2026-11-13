package eu.lelaps.feature.device

import eu.lelaps.core.common.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryRulesTest {
    @Test
    fun `phone makers are found from manufacturer or brand`() {
        assertEquals(PhoneMaker.SAMSUNG, BatteryRules.maker("samsung", "samsung"))
        assertEquals(PhoneMaker.XIAOMI, BatteryRules.maker("Xiaomi", "Redmi"))
        assertEquals(PhoneMaker.XIAOMI, BatteryRules.maker("Xiaomi", "POCO"))
        assertEquals(PhoneMaker.HUAWEI, BatteryRules.maker("HUAWEI", "HUAWEI"))
        assertEquals(PhoneMaker.HUAWEI, BatteryRules.maker("HONOR", "HONOR"))
        assertEquals(PhoneMaker.OPPO, BatteryRules.maker("OPPO", "OPPO"))
        assertEquals(PhoneMaker.OPPO, BatteryRules.maker("realme", "realme"))
        assertEquals(PhoneMaker.OPPO, BatteryRules.maker("OnePlus", "OnePlus"))
        assertEquals(PhoneMaker.VIVO, BatteryRules.maker("vivo", "iQOO"))
        assertEquals(PhoneMaker.OTHER, BatteryRules.maker("Google", "google"))
        assertEquals(PhoneMaker.OTHER, BatteryRules.maker(null, null))
    }

    @Test
    fun `only strict phone makers need the guide`() {
        assertTrue(BatteryRules.strict(PhoneMaker.SAMSUNG))
        assertTrue(BatteryRules.strict(PhoneMaker.XIAOMI))
        assertFalse(BatteryRules.strict(PhoneMaker.OTHER))
    }

    @Test
    fun `battery saving on a strict phone is caution until Lelaps is let run`() {
        assertEquals(RiskLevel.CAUTION, BatteryRules.level(exempt = false, maker = PhoneMaker.SAMSUNG))
        assertEquals(RiskLevel.SAFE, BatteryRules.level(exempt = true, maker = PhoneMaker.SAMSUNG))
        assertEquals(RiskLevel.SAFE, BatteryRules.level(exempt = false, maker = PhoneMaker.OTHER))
    }
}
