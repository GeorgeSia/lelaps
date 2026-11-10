package eu.lelaps.feature.wifi

import org.junit.Assert.assertEquals
import org.junit.Test

class WifiRulesTest {
    @Test
    fun `open security type is open`() {
        assertEquals(WifiSecurity.OPEN, WifiRules.fromSecurityType(0))
    }

    @Test
    fun `enhanced open and wpa are secured`() {
        assertEquals(WifiSecurity.SECURED, WifiRules.fromSecurityType(6))
        assertEquals(WifiSecurity.SECURED, WifiRules.fromSecurityType(2))
        assertEquals(WifiSecurity.UNKNOWN, WifiRules.fromSecurityType(-1))
    }

    @Test
    fun `scan capabilities`() {
        assertEquals(WifiSecurity.OPEN, WifiRules.fromCapabilities("[ESS]"))
        assertEquals(WifiSecurity.SECURED, WifiRules.fromCapabilities("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"))
        assertEquals(WifiSecurity.SECURED, WifiRules.fromCapabilities("[RSN-SAE-CCMP][ESS]"))
        assertEquals(WifiSecurity.SECURED, WifiRules.fromCapabilities("[RSN-OWE-CCMP][ESS]"))
    }
}
