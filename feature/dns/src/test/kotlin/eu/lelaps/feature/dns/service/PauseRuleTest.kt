package eu.lelaps.feature.dns.service

import eu.lelaps.feature.dns.service.PauseRule.Tunnel
import org.junit.Assert.assertEquals
import org.junit.Test

class PauseRuleTest {
    private val now = 1_000_000L

    @Test
    fun `pause closes the running tunnel`() {
        assertEquals(Tunnel.CLOSE, PauseRule.tunnel(now + 300_000, now, tunnelUp = true, DnsStatus.RUNNING))
    }

    @Test
    fun `pause also closes it while the private dns warning shows`() {
        assertEquals(Tunnel.CLOSE, PauseRule.tunnel(now + 300_000, now, tunnelUp = true, DnsStatus.PRIVATE_DNS))
    }

    @Test
    fun `end of the pause opens the tunnel again`() {
        assertEquals(Tunnel.OPEN, PauseRule.tunnel(now - 1, now, tunnelUp = false, DnsStatus.PAUSED))
    }

    @Test
    fun `pause cancelled from the tile opens the tunnel again`() {
        assertEquals(Tunnel.OPEN, PauseRule.tunnel(0, now, tunnelUp = false, DnsStatus.PAUSED))
    }

    @Test
    fun `still paused keeps the tunnel closed`() {
        assertEquals(Tunnel.KEEP, PauseRule.tunnel(now + 1, now, tunnelUp = false, DnsStatus.PAUSED))
    }

    @Test
    fun `not paused and running changes nothing`() {
        assertEquals(Tunnel.KEEP, PauseRule.tunnel(0, now, tunnelUp = true, DnsStatus.RUNNING))
    }

    @Test
    fun `a stopped filter is not opened by the pause timer`() {
        for (s in listOf(DnsStatus.OTHER_VPN, DnsStatus.STOPPED, DnsStatus.NEEDS_PERMISSION, DnsStatus.OFF)) {
            assertEquals(s.name, Tunnel.KEEP, PauseRule.tunnel(0, now, tunnelUp = false, s))
        }
    }
}
