package eu.lelaps.feature.dns.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkBlockRuleTest {
    @Test
    fun `many failed lookups on a network with internet means the network blocks safe checks`() {
        assertEquals(DnsStatus.NETWORK_BLOCKS, NetworkBlockRule.next(DnsStatus.RUNNING, 5, internetWorks = true))
    }

    @Test
    fun `a few failures are not enough`() {
        assertNull(NetworkBlockRule.next(DnsStatus.RUNNING, 4, internetWorks = true))
    }

    @Test
    fun `no internet at all is not a blocking network`() {
        assertNull(NetworkBlockRule.next(DnsStatus.RUNNING, 50, internetWorks = false))
    }

    @Test
    fun `one answer clears the warning`() {
        assertEquals(DnsStatus.RUNNING, NetworkBlockRule.next(DnsStatus.NETWORK_BLOCKS, 0, internetWorks = true))
    }

    @Test
    fun `other states are left alone`() {
        assertNull(NetworkBlockRule.next(DnsStatus.PAUSED, 9, internetWorks = true))
        assertNull(NetworkBlockRule.next(DnsStatus.OTHER_VPN, 9, internetWorks = true))
    }

    @Test
    fun `pause on this network ends on another network only`() {
        assertFalse(NetworkBlockRule.resume(pausedNetwork = "101", currentNetwork = "101"))
        assertTrue(NetworkBlockRule.resume(pausedNetwork = "101", currentNetwork = "102"))
        assertFalse(NetworkBlockRule.resume(pausedNetwork = "101", currentNetwork = null))
        assertFalse(NetworkBlockRule.resume(pausedNetwork = null, currentNetwork = "102"))
    }
}
