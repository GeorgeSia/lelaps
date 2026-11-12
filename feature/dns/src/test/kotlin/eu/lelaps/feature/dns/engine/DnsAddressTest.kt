package eu.lelaps.feature.dns.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsAddressTest {
    @Test
    fun `a word is not a valid server for any type (QA B14)`() {
        assertFalse(DnsAddress.validDoh("abc"))
        assertFalse(DnsAddress.validDot("abc"))
        assertFalse(DnsAddress.validPlain("abc"))
    }

    @Test
    fun `real addresses are valid`() {
        assertTrue(DnsAddress.validDoh("https://dns.quad9.net/dns-query"))
        assertTrue(DnsAddress.validDot("dns.quad9.net"))
        assertTrue(DnsAddress.validPlain("192.168.1.2"))
    }
}
