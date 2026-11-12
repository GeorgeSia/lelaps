package eu.lelaps.feature.dns.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrivateDnsRuleTest {
    @Test
    fun `strict private dns turned on while running shows the warning`() {
        assertEquals(DnsStatus.PRIVATE_DNS, PrivateDnsRule.next(DnsStatus.RUNNING, strict = true))
    }

    @Test
    fun `strict private dns turned off goes back to running`() {
        assertEquals(DnsStatus.RUNNING, PrivateDnsRule.next(DnsStatus.PRIVATE_DNS, strict = false))
    }

    @Test
    fun `no change when nothing changed`() {
        assertNull(PrivateDnsRule.next(DnsStatus.RUNNING, strict = false))
        assertNull(PrivateDnsRule.next(DnsStatus.PRIVATE_DNS, strict = true))
    }

    @Test
    fun `pause and stopped states are left alone`() {
        for (s in listOf(DnsStatus.PAUSED, DnsStatus.OTHER_VPN, DnsStatus.STOPPED, DnsStatus.OFF)) {
            assertNull(s.name, PrivateDnsRule.next(s, strict = true))
            assertNull(s.name, PrivateDnsRule.next(s, strict = false))
        }
    }
}
