package eu.lelaps.feature.dns.engine

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ssl.SSLSocketFactory

/** Security check L7: smaller website-protection findings. */
class UpstreamHardeningTest {
    private val query = DnsMessage.buildQuery(0x1234, "big.example", DnsMessage.TYPE_A)

    @Test
    fun `a server address is read the way the connection reads it`() {
        // OkHttp connects to evil.com here: "good.com:pw" is only a user name and password.
        assertFalse(DnsAddress.validDoh("https://good.com:pw@evil.com/dns-query"))
        assertFalse(DnsAddress.validDoh("https://user@dns.quad9.net/dns-query"))
        assertFalse(DnsAddress.validDoh("http://dns.quad9.net/dns-query"))
        assertTrue(DnsAddress.validDoh(" HTTPS://DNS.Quad9.net/dns-query "))
        assertTrue(DnsAddress.validDoh("https://dns.example.com:8443/dns-query"))
        assertTrue(DnsAddress.validDoh("https://9.9.9.9/dns-query"))
    }

    @Test
    fun `an answer bigger than the tunnel becomes a short reply that says it was cut`() {
        val reply = DnsMessage.fitting(query, ByteArray(3000), maxSize = 1472)!!
        val q = DnsMessage.parseQuestion(reply)
        assertEquals(0x1234, q.id)
        assertEquals("big.example", q.name)
        assertEquals(q.questionEnd, reply.size)
        assertEquals("response", 0x80, reply[2].toInt() and 0x80)
        assertEquals("truncated", 0x02, reply[2].toInt() and 0x02)
        assertEquals("no answers", 0, (reply[6].toInt() shl 8) or reply[7].toInt())
        val small = ByteArray(100)
        assertSame(small, DnsMessage.fitting(query, small, maxSize = 1472))
        assertNull(DnsMessage.fitting(byteArrayOf(1, 2), ByteArray(3000), maxSize = 1472))
    }

    @Test
    fun `a huge answer from a DNS server is refused`() =
        runBlocking {
            val server = MockWebServer()
            server.enqueue(MockResponse.Builder().body(Buffer().write(ByteArray(70_000))).build())
            server.start()
            try {
                val doh = DohResolver(OkHttpClient(), server.url("/dns-query").toString(), emptyMap())
                assertFalse(doh.resolve(query).isSuccess)
            } finally {
                server.close()
            }
        }

    @Test
    fun `the connection is closed when the secure part fails`() =
        runBlocking {
            val loopback = InetAddress.getLoopbackAddress()
            ServerSocket(0, 1, loopback).use { server ->
                val dot = DotResolver("dot.test", server.localPort, noTls, mapOf("dot.test" to listOf(loopback)))
                assertFalse(dot.resolve(query).isSuccess)
                server.accept().use { s ->
                    s.soTimeout = 3000
                    assertEquals("closed by Lelaps", -1, s.getInputStream().read())
                }
            }
        }

    /** A secure part that always fails, as on a network that breaks TLS. */
    private val noTls =
        object : SSLSocketFactory() {
            override fun getDefaultCipherSuites() = emptyArray<String>()

            override fun getSupportedCipherSuites() = emptyArray<String>()

            override fun createSocket(
                s: Socket?,
                host: String?,
                port: Int,
                autoClose: Boolean,
            ): Socket = throw IOException("no TLS")

            override fun createSocket(
                host: String?,
                port: Int,
            ): Socket = throw IOException("no TLS")

            override fun createSocket(
                host: String?,
                port: Int,
                localHost: InetAddress?,
                localPort: Int,
            ): Socket = throw IOException("no TLS")

            override fun createSocket(
                host: InetAddress?,
                port: Int,
            ): Socket = throw IOException("no TLS")

            override fun createSocket(
                address: InetAddress?,
                port: Int,
                localAddress: InetAddress?,
                localPort: Int,
            ): Socket = throw IOException("no TLS")
        }

    @Test
    fun `Quad9 is reached at its fixed addresses before asking the network`() {
        val addresses = DohResolver.QUAD9_BOOTSTRAP.getValue(SecureChain.QUAD9_TLS_HOST)
        assertEquals(
            addresses,
            DohResolver.BootstrapDns(DohResolver.QUAD9_BOOTSTRAP).lookup(SecureChain.QUAD9_TLS_HOST),
        )
    }
}
