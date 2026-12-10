package eu.lelaps.feature.dns.engine

import eu.lelaps.core.data.settings.DnsServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerCheckTest {
    @Test
    fun `an http address is refused as not encrypted`() {
        assertEquals(
            ServerCheck.Problem.NOT_ENCRYPTED,
            ServerCheck.problem(DnsServer(DnsServer.Kind.DOH, "http://dns.example.com/dns-query")),
        )
    }

    @Test
    fun `an ip address typed as https server is refused as not encrypted`() {
        assertEquals(
            ServerCheck.Problem.NOT_ENCRYPTED,
            ServerCheck.problem(DnsServer(DnsServer.Kind.DOH, "192.168.1.2")),
        )
    }

    @Test
    fun `a plain server from an old version is refused as not encrypted`() {
        assertEquals(ServerCheck.Problem.NOT_ENCRYPTED, ServerCheck.problem(DnsServer(DnsServer.Kind.PLAIN, "9.9.9.9")))
    }

    @Test
    fun `a word is refused as not valid`() {
        assertEquals(ServerCheck.Problem.INVALID, ServerCheck.problem(DnsServer(DnsServer.Kind.DOH, "abc")))
        assertEquals(ServerCheck.Problem.INVALID, ServerCheck.problem(DnsServer(DnsServer.Kind.DOT, "abc")))
    }

    @Test
    fun `encrypted servers and Quad9 pass`() {
        assertNull(ServerCheck.problem(DnsServer.QUAD9))
        assertNull(ServerCheck.problem(DnsServer(DnsServer.Kind.DOH, "https://dns.adguard-dns.com/dns-query")))
        assertNull(ServerCheck.problem(DnsServer(DnsServer.Kind.DOT, "dns.quad9.net")))
    }
}
