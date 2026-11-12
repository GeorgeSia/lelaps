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

    private val h = 6 * 60 * 60 * 1000L

    @Test
    fun `first open wifi alerts`() {
        assertEquals(true, WifiRules.shouldAlert(identity = null, lastIdentity = null, lastAt = 0, now = 1_000))
    }

    @Test
    fun `reconnecting to an open wifi within 6 hours does not alert again`() {
        assertEquals(
            false,
            WifiRules.shouldAlert(
                identity = null,
                lastIdentity = null,
                lastAt = 1_000,
                now =
                    1_000 + 60_000,
            ),
        )
        assertEquals(
            false,
            WifiRules.shouldAlert(
                identity = "a",
                lastIdentity = "a",
                lastAt = 1_000,
                now =
                    1_000 + h - 1,
            ),
        )
    }

    @Test
    fun `after 6 hours it alerts again`() {
        assertEquals(true, WifiRules.shouldAlert(identity = null, lastIdentity = null, lastAt = 1_000, now = 1_000 + h))
    }

    @Test
    fun `a different known wifi alerts at once`() {
        assertEquals(true, WifiRules.shouldAlert(identity = "b", lastIdentity = "a", lastAt = 1_000, now = 2_000))
    }

    @Test
    fun `unknown name never counts as a different wifi`() {
        assertEquals(false, WifiRules.shouldAlert(identity = null, lastIdentity = "a", lastAt = 1_000, now = 2_000))
        assertEquals(false, WifiRules.shouldAlert(identity = "a", lastIdentity = null, lastAt = 1_000, now = 2_000))
    }

    @Test
    fun `hidden name gives no identity, a real name gives a stable fingerprint without the name`() {
        assertEquals(null, WifiRules.identity(null))
        assertEquals(null, WifiRules.identity("<unknown ssid>"))
        assertEquals(WifiRules.identity("\"Cafe\""), WifiRules.identity("\"Cafe\""))
        assertEquals(false, WifiRules.identity("\"Cafe\"")!!.contains("Cafe"))
    }
}
