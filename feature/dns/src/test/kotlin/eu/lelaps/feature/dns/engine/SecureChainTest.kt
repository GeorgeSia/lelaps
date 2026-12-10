package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.settings.DnsServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureChainTest {
    private val ok = UpstreamResolver { Outcome.Success(byteArrayOf(1)) }

    private fun failing(log: MutableList<String>, name: String) =
        UpstreamResolver {
            log += name
            Outcome.Failure(AppError.Network("blocked"))
        }

    @Test
    fun `a saved plain server is never used and becomes Quad9`() {
        assertEquals(DnsServer.QUAD9, SecureChain.effective(DnsServer(DnsServer.Kind.PLAIN, "192.168.1.2")))
    }

    @Test
    fun `an invalid encrypted server becomes Quad9`() {
        assertEquals(DnsServer.QUAD9, SecureChain.effective(DnsServer(DnsServer.Kind.DOH, "http://dns.example.com")))
    }

    @Test
    fun `valid https and tls servers are kept`() {
        val doh = DnsServer(DnsServer.Kind.DOH, "https://dns.adguard-dns.com/dns-query")
        val dot = DnsServer(DnsServer.Kind.DOT, "dns.quad9.net")
        assertEquals(doh, SecureChain.effective(doh))
        assertEquals(dot, SecureChain.effective(dot))
    }

    @Test
    fun `only https and tls servers count as encrypted`() {
        assertTrue(SecureChain.encrypted(DnsServer(DnsServer.Kind.DOH, "https://dns.quad9.net/dns-query")))
        assertTrue(SecureChain.encrypted(DnsServer(DnsServer.Kind.DOT, "dns.quad9.net")))
        assertFalse(SecureChain.encrypted(DnsServer(DnsServer.Kind.PLAIN, "9.9.9.9")))
        assertFalse(SecureChain.encrypted(DnsServer(DnsServer.Kind.DOH, "http://dns.quad9.net/dns-query")))
    }

    @Test
    fun `own server then Quad9 https then Quad9 tls`() =
        runTest {
            val log = mutableListOf<String>()
            val chain =
                SecureChain.build(
                    custom = failing(log, "own"),
                    quad9Https = failing(log, "https"),
                    quad9Tls = { query ->
                        log += "tls"
                        ok.resolve(query)
                    },
                )
            assertTrue(chain.resolve(byteArrayOf()).isSuccess)
            assertEquals(listOf("own", "https", "tls"), log)
        }

    @Test
    fun `fails when every encrypted route is blocked`() =
        runTest {
            val log = mutableListOf<String>()
            val chain = SecureChain.build(null, failing(log, "https"), failing(log, "tls"))
            assertFalse(chain.resolve(byteArrayOf()).isSuccess)
            assertEquals(listOf("https", "tls"), log)
        }

    @Test
    fun `watched resolver counts failures in a row and resets on success`() =
        runTest {
            var answer = false
            val seen = mutableListOf<Int>()
            val watched =
                WatchedResolver({
                    if (answer) Outcome.Success(byteArrayOf(1)) else Outcome.Failure(AppError.Network("x"))
                }) {
                    seen += it
                }
            repeat(3) { watched.resolve(byteArrayOf()) }
            answer = true
            watched.resolve(byteArrayOf())
            assertEquals(listOf(1, 2, 3, 0), seen)
        }
}
