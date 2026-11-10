package eu.lelaps.feature.dns.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.nio.ByteBuffer

class DnsCodecTest {
    @Test
    fun `parses question of built query`() {
        val q = DnsMessage.parseQuestion(DnsMessage.buildQuery(0x1234, "Login.Evil.Example", DnsMessage.TYPE_A))
        assertEquals(0x1234, q.id)
        assertEquals("login.evil.example", q.name)
        assertEquals(DnsMessage.TYPE_A, q.type)
    }

    @Test
    fun `blocked A answer is 0_0_0_0 with same id`() {
        val query = DnsMessage.buildQuery(7, "evil.example", DnsMessage.TYPE_A)
        val q = DnsMessage.parseQuestion(query)
        val resp = DnsMessage.blockedResponse(query, q)
        val b = ByteBuffer.wrap(resp)
        assertEquals(7, b.getShort(0).toInt())
        assertEquals(0x80, resp[2].toInt() and 0x80) // QR
        assertEquals(1, b.getShort(6).toInt()) // one answer
        assertArrayEquals(ByteArray(4), resp.copyOfRange(resp.size - 4, resp.size))
        assertEquals("evil.example", DnsMessage.parseQuestion(resp).name)
    }

    @Test
    fun `blocked HTTPS query gets no data`() {
        val query = DnsMessage.buildQuery(9, "evil.example", DnsMessage.TYPE_HTTPS)
        val resp = DnsMessage.blockedResponse(query, DnsMessage.parseQuestion(query))
        assertEquals(0, ByteBuffer.wrap(resp).getShort(6).toInt())
        assertEquals(DnsMessage.RCODE_NOERROR, DnsMessage.rcode(resp))
    }

    @Test
    fun `servfail keeps question`() {
        val query = DnsMessage.buildQuery(3, "a.example", DnsMessage.TYPE_A)
        val q = DnsMessage.parseQuestion(query)
        val resp = DnsMessage.errorResponse(query, q, DnsMessage.RCODE_SERVFAIL)
        assertEquals(DnsMessage.RCODE_SERVFAIL, DnsMessage.rcode(resp))
        assertEquals("a.example", DnsMessage.parseQuestion(resp).name)
    }

    @Test
    fun `reads cname chain with compression`() {
        // Response: www.shop.example CNAME track.cdn.example ; track.cdn.example A 1.2.3.4
        val query = DnsMessage.buildQuery(1, "www.shop.example", DnsMessage.TYPE_A)
        val q = DnsMessage.parseQuestion(query)
        val b = ByteBuffer.allocate(200)
        b.put(query, 0, q.questionEnd)
        b.putShort(2, 0x8180.toShort())
        b.putShort(6, 2)
        b.position(q.questionEnd)
        // answer 1: name ptr -> 12, CNAME
        val target =
            byteArrayOf(5) + "track".toByteArray() + byteArrayOf(3) + "cdn".toByteArray() + byteArrayOf(7) +
                "example".toByteArray() +
                byteArrayOf(0)
        b.putShort(0xC00C.toShort()).putShort(5).putShort(1).putInt(60).putShort(target.size.toShort()).put(target)
        val targetPos = q.questionEnd + 12
        b.putShort(
            (0xC000 or targetPos).toShort(),
        ).putShort(1).putShort(1).putInt(60).putShort(4).put(byteArrayOf(1, 2, 3, 4))
        val msg = b.array().copyOf(b.position())
        assertEquals(listOf("track.cdn.example"), DnsMessage.cnameTargets(msg))
    }

    @Test(expected = IOException::class)
    fun `pointer loop is rejected`() {
        val msg = ByteArray(14)
        msg[5] = 1
        msg[12] = 0xC0.toByte()
        msg[13] = 12
        DnsMessage.parseQuestion(msg)
    }

    @Test
    fun `ipv4 udp round trip with valid header checksum`() {
        val src = InetAddress.getByName("10.111.222.1")
        val dst = InetAddress.getByName("10.111.222.2")
        val raw = IpPacket.buildV4(src, dst, 40000, 53, byteArrayOf(1, 2, 3))
        assertEquals(0, IpPacket.checksum(raw, 0, 20, 0))
        val p = IpPacket.parseUdp(raw)!!
        assertEquals(53, p.destinationPort)
        assertArrayEquals(byteArrayOf(1, 2, 3), p.payload)
        val reply = IpPacket.parseUdp(IpPacket.buildReply(p, byteArrayOf(9)))!!
        assertEquals(dst, reply.source)
        assertEquals(40000, reply.destinationPort)
    }

    @Test
    fun `ipv6 udp round trip with valid checksum`() {
        val src = InetAddress.getByName("fd00::1")
        val dst = InetAddress.getByName("fd00::2")
        val raw = IpPacket.buildV6(src, dst, 5000, 53, byteArrayOf(4, 5))
        val p = IpPacket.parseUdp(raw)!!
        assertEquals(6, p.ipVersion)
        assertEquals(src, p.source)
        assertArrayEquals(byteArrayOf(4, 5), p.payload)
    }

    @Test
    fun `tcp packet is ignored`() {
        val raw =
            IpPacket.buildV4(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("2.2.2.2"),
                1,
                2,
                byteArrayOf(),
            )
        raw[9] = 6
        assertNull(IpPacket.parseUdp(raw))
    }
}
