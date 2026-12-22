package eu.lelaps.feature.dns.engine

import java.io.IOException
import java.nio.ByteBuffer

/** Minimal DNS message reader/writer (RFC 1035). Enough for filtering. */
object DnsMessage {
    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28
    const val TYPE_HTTPS = 65
    const val RCODE_NOERROR = 0
    const val RCODE_SERVFAIL = 2
    const val RCODE_NXDOMAIN = 3
    const val RCODE_REFUSED = 5
    private const val HEADER = 12
    private const val FLAG_TC = 0x02
    private const val MAX_POINTERS = 32

    data class Question(
        val id: Int,
        val name: String,
        val type: Int,
        val qclass: Int,
        /** Byte length of header + question section (to copy it into replies). */
        val questionEnd: Int,
    )

    /** Reads the first question of a query. Throws [IOException] on bad input. */
    fun parseQuestion(msg: ByteArray): Question {
        if (msg.size < HEADER) throw IOException("dns: too short")
        val buf = ByteBuffer.wrap(msg)
        val id = buf.getShort(0).toInt() and 0xFFFF
        val qdCount = buf.getShort(4).toInt() and 0xFFFF
        if (qdCount < 1) throw IOException("dns: no question")
        val (name, end) = readName(msg, HEADER)
        if (end + 4 > msg.size) throw IOException("dns: truncated question")
        val type = buf.getShort(end).toInt() and 0xFFFF
        val qclass = buf.getShort(end + 2).toInt() and 0xFFFF
        return Question(id, name, type, qclass, end + 4)
    }

    /** All CNAME targets in the answer section of a response (development-steps 3.17). */
    fun cnameTargets(msg: ByteArray): List<String> {
        if (msg.size < HEADER) return emptyList()
        val buf = ByteBuffer.wrap(msg)
        val qd = buf.getShort(4).toInt() and 0xFFFF
        val an = buf.getShort(6).toInt() and 0xFFFF
        var pos = HEADER
        repeat(qd) {
            pos = readName(msg, pos).second + 4
        }
        val out = ArrayList<String>()
        repeat(an) {
            if (pos >= msg.size) return out
            pos = readName(msg, pos).second
            if (pos + 10 > msg.size) return out
            val type = buf.getShort(pos).toInt() and 0xFFFF
            val rdLen = buf.getShort(pos + 8).toInt() and 0xFFFF
            val rdStart = pos + 10
            if (rdStart + rdLen > msg.size) return out
            if (type == TYPE_CNAME) out += readName(msg, rdStart).first
            pos = rdStart + rdLen
        }
        return out
    }

    /** Response code of a DNS response. */
    fun rcode(msg: ByteArray): Int = if (msg.size < 4) RCODE_SERVFAIL else msg[3].toInt() and 0x0F

    /**
     * Blocked answer: A -> 0.0.0.0, AAAA -> ::, other types -> no data. Apps fail fast instead of timing out.
     */
    fun blockedResponse(
        query: ByteArray,
        q: Question,
    ): ByteArray {
        val rdata =
            when (q.type) {
                TYPE_A -> ByteArray(4)
                TYPE_AAAA -> ByteArray(16)
                else -> null
            }
        val answerLen = if (rdata != null) 12 + rdata.size else 0
        val out = ByteBuffer.allocate(q.questionEnd + answerLen)
        out.put(query, 0, q.questionEnd)
        // Flags: QR=1, keep opcode + RD, RA=1, rcode=0
        val rd = query[2].toInt() and 0x01
        out.put(2, (0x80 or (query[2].toInt() and 0x78) or rd).toByte())
        out.put(3, 0x80.toByte())
        out.putShort(4, 1) // qdcount
        out.putShort(6, if (rdata != null) 1 else 0) // ancount
        out.putShort(8, 0)
        out.putShort(10, 0)
        if (rdata != null) {
            out.position(q.questionEnd)
            out.putShort(0xC00C.toShort()) // pointer to question name
            out.putShort(q.type.toShort())
            out.putShort(q.qclass.toShort())
            out.putInt(BLOCK_TTL)
            out.putShort(rdata.size.toShort())
            out.put(rdata)
        }
        return out.array()
    }

    /** Error answer with only the question (SERVFAIL when upstream fails). */
    fun errorResponse(
        query: ByteArray,
        q: Question,
        rcode: Int,
    ): ByteArray {
        val out = query.copyOf(q.questionEnd)
        out[2] = (0x80 or (query[2].toInt() and 0x79)).toByte()
        out[3] = (0x80 or (rcode and 0x0F)).toByte()
        out[4] = 0
        out[5] = 1
        for (i in 6 until HEADER) out[i] = 0
        return out
    }

    /**
     * Security check L7: an answer bigger than the tunnel can carry ([maxSize]) becomes the question alone with the
     * "truncated" flag (RFC 1035 TC), as a DNS server does when an answer does not fit. Null if the query is broken.
     */
    fun fitting(
        query: ByteArray,
        answer: ByteArray,
        maxSize: Int,
    ): ByteArray? {
        if (answer.size <= maxSize) return answer
        return try {
            val out = errorResponse(query, parseQuestion(query), RCODE_NOERROR)
            out[2] = (out[2].toInt() or FLAG_TC).toByte()
            out
        } catch (e: IOException) {
            null
        }
    }

    /** Builds a simple query (for the "test server" button and tests). */
    fun buildQuery(
        id: Int,
        name: String,
        type: Int,
    ): ByteArray {
        val labels = name.trimEnd('.').split('.')
        val nameLen = labels.sumOf { it.length + 1 } + 1
        val buf = ByteBuffer.allocate(HEADER + nameLen + 4)
        buf.putShort(id.toShort())
        buf.putShort(0x0100) // RD
        buf.putShort(1)
        buf.putShort(0)
        buf.putShort(0)
        buf.putShort(0)
        labels.forEach { label ->
            buf.put(label.length.toByte())
            buf.put(label.toByteArray(Charsets.US_ASCII))
        }
        buf.put(0)
        buf.putShort(type.toShort())
        buf.putShort(1)
        return buf.array()
    }

    /** Reads a (possibly compressed) name. Returns the name and the position after it at [start]. */
    internal fun readName(
        msg: ByteArray,
        start: Int,
    ): Pair<String, Int> {
        val sb = StringBuilder()
        var pos = start
        var end = -1
        var jumps = 0
        while (true) {
            if (pos >= msg.size) throw IOException("dns: name out of range")
            val len = msg[pos].toInt() and 0xFF
            when {
                len == 0 -> {
                    if (end < 0) end = pos + 1
                    break
                }
                len and 0xC0 == 0xC0 -> {
                    if (pos + 1 >= msg.size) throw IOException("dns: bad pointer")
                    if (end < 0) end = pos + 2
                    if (++jumps > MAX_POINTERS) throw IOException("dns: pointer loop")
                    pos = ((len and 0x3F) shl 8) or (msg[pos + 1].toInt() and 0xFF)
                }
                len > 63 -> throw IOException("dns: bad label")
                else -> {
                    if (pos + 1 + len > msg.size) throw IOException("dns: label out of range")
                    if (sb.isNotEmpty()) sb.append('.')
                    for (i in 1..len) sb.append((msg[pos + i].toInt() and 0xFF).toChar())
                    pos += len + 1
                }
            }
        }
        return sb.toString().lowercase() to end
    }

    private const val BLOCK_TTL = 60
}
