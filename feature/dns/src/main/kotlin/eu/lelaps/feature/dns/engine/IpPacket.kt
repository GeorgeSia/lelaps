package eu.lelaps.feature.dns.engine

import java.net.InetAddress
import java.nio.ByteBuffer

/** A UDP datagram read from the VPN interface (IPv4 or IPv6). */
data class UdpPacket(
    val ipVersion: Int,
    val source: InetAddress,
    val destination: InetAddress,
    val sourcePort: Int,
    val destinationPort: Int,
    val payload: ByteArray,
) {
    override fun equals(other: Any?) =
        other is UdpPacket &&
            ipVersion == other.ipVersion &&
            source == other.source &&
            destination == other.destination &&
            sourcePort == other.sourcePort &&
            destinationPort == other.destinationPort &&
            payload.contentEquals(other.payload)

    override fun hashCode() = 31 * source.hashCode() + sourcePort
}

/** Reads and writes raw IP/UDP packets for the VPN interface. */
object IpPacket {
    private const val PROTO_UDP = 17
    private const val IPV6_HEADER = 40

    /** Returns null for anything that is not a plain UDP packet. */
    fun parseUdp(
        packet: ByteArray,
        length: Int = packet.size,
    ): UdpPacket? {
        if (length < 1) return null
        return when ((packet[0].toInt() and 0xF0) ushr 4) {
            4 -> parseV4(packet, length)
            6 -> parseV6(packet, length)
            else -> null
        }
    }

    private fun parseV4(
        p: ByteArray,
        length: Int,
    ): UdpPacket? {
        if (length < 20) return null
        val ihl = (p[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        if (p[9].toInt() and 0xFF != PROTO_UDP) return null
        val flagsFrag = ((p[6].toInt() and 0xFF) shl 8) or (p[7].toInt() and 0xFF)
        if (flagsFrag and 0x3FFF != 0) return null // fragmented
        val src = InetAddress.getByAddress(p.copyOfRange(12, 16))
        val dst = InetAddress.getByAddress(p.copyOfRange(16, 20))
        return udp(4, p, ihl, length, src, dst)
    }

    private fun parseV6(
        p: ByteArray,
        length: Int,
    ): UdpPacket? {
        if (length < IPV6_HEADER + 8) return null
        if (p[6].toInt() and 0xFF != PROTO_UDP) return null // extension headers not supported
        val src = InetAddress.getByAddress(p.copyOfRange(8, 24))
        val dst = InetAddress.getByAddress(p.copyOfRange(24, 40))
        return udp(6, p, IPV6_HEADER, length, src, dst)
    }

    private fun udp(
        version: Int,
        p: ByteArray,
        offset: Int,
        length: Int,
        src: InetAddress,
        dst: InetAddress,
    ): UdpPacket? {
        val b = ByteBuffer.wrap(p, 0, length)
        val srcPort = b.getShort(offset).toInt() and 0xFFFF
        val dstPort = b.getShort(offset + 2).toInt() and 0xFFFF
        val udpLen = b.getShort(offset + 4).toInt() and 0xFFFF
        if (udpLen < 8 || offset + udpLen > length) return null
        return UdpPacket(version, src, dst, srcPort, dstPort, p.copyOfRange(offset + 8, offset + udpLen))
    }

    /** IP and UDP header bytes of a reply to [request]. */
    fun headerSize(request: UdpPacket): Int = if (request.ipVersion == 4) 20 + 8 else 40 + 8

    /** Builds the reply packet: addresses and ports swapped, new payload. */
    fun buildReply(
        request: UdpPacket,
        payload: ByteArray,
    ): ByteArray =
        if (request.ipVersion == 4) {
            buildV4(request.destination, request.source, request.destinationPort, request.sourcePort, payload)
        } else {
            buildV6(request.destination, request.source, request.destinationPort, request.sourcePort, payload)
        }

    fun buildV4(
        src: InetAddress,
        dst: InetAddress,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val total = 20 + 8 + payload.size
        val b = ByteBuffer.allocate(total)
        b.put(0x45.toByte())
        b.put(0)
        b.putShort(total.toShort())
        b.putShort(0)
        b.putShort(0x4000.toShort()) // don't fragment
        b.put(64)
        b.put(PROTO_UDP.toByte())
        b.putShort(0)
        b.put(src.address)
        b.put(dst.address)
        b.putShort(12 - 2, checksum(b.array(), 0, 20, 0).toShort())
        b.position(20)
        b.putShort(srcPort.toShort())
        b.putShort(dstPort.toShort())
        b.putShort((8 + payload.size).toShort())
        b.putShort(0) // UDP checksum optional for IPv4
        b.put(payload)
        return b.array()
    }

    fun buildV6(
        src: InetAddress,
        dst: InetAddress,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpLen = 8 + payload.size
        val b = ByteBuffer.allocate(IPV6_HEADER + udpLen)
        b.putInt(0x60000000)
        b.putShort(udpLen.toShort())
        b.put(PROTO_UDP.toByte())
        b.put(64)
        b.put(src.address)
        b.put(dst.address)
        b.putShort(srcPort.toShort())
        b.putShort(dstPort.toShort())
        b.putShort(udpLen.toShort())
        b.putShort(0)
        b.put(payload)
        // Pseudo-header checksum (mandatory for IPv6).
        var sum = 0L
        sum = add16(sum, src.address)
        sum = add16(sum, dst.address)
        sum += udpLen.toLong()
        sum += PROTO_UDP.toLong()
        var c = checksum(b.array(), IPV6_HEADER, udpLen, sum)
        if (c == 0) c = 0xFFFF
        b.putShort(IPV6_HEADER + 6, c.toShort())
        return b.array()
    }

    private fun add16(
        start: Long,
        bytes: ByteArray,
    ): Long {
        var sum = start
        var i = 0
        while (i < bytes.size) {
            sum += ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            i += 2
        }
        return sum
    }

    /** Internet checksum (RFC 1071). */
    fun checksum(
        data: ByteArray,
        offset: Int,
        length: Int,
        initial: Long,
    ): Int {
        var sum = initial
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }
}
