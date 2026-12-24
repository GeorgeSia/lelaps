package eu.lelaps.core.lists

import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Bloom filter for very large lists where a rare false "yes" is acceptable (new domains -> CAUTION only).
 * Header (32 bytes): magic "LLPB" | format u16 | k u16 | bits i64 | version i64 | count u32 | reserved 4.
 */
class BloomFile private constructor(
    private val bits: ByteBuffer,
    private val bitCount: Long,
    private val k: Int,
    val version: Long,
    val count: Int,
) {
    fun mightContain(normalized: String): Boolean {
        val (h1, h2) = Domains.hash2(normalized)
        for (i in 0 until k) {
            val bit = Math.floorMod(h1 + i * h2, bitCount)
            val byte = bits.get((bit ushr 3).toInt()).toInt()
            if (byte and (1 shl (bit and 7).toInt()) == 0) return false
        }
        return true
    }

    fun asDomainSet(): DomainSet =
        object : DomainSet {
            override fun containsExact(normalized: String) = mightContain(normalized)
        }

    companion object {
        const val MAGIC = 0x4C4C5042 // "LLPB"
        const val HEADER = 32
        private const val FORMAT = 1

        /** Real filters use up to 16 lookups; far more would slow every website check (security check L7). */
        private const val MAX_K = 32

        /**
         * Writes a filter of [domains] that matches none of the [known] sites (unless one is in [domains]): a
         * filter matches some other names by accident, and a well-known shop must never be one of them. Returns
         * how many of [domains] the filter no longer finds because of that.
         */
        fun build(
            domains: Collection<String>,
            falsePositiveRate: Double,
            version: Long,
            file: File,
            known: Collection<String> = emptyList(),
        ): Int {
            val n = domains.size.coerceAtLeast(1)
            val m = ceil(-n * ln(falsePositiveRate) / (ln(2.0) * ln(2.0))).toLong().coerceAtLeast(64)
            val k = (m.toDouble() / n * ln(2.0)).roundToInt().coerceIn(1, 16)
            val bytes = ByteArray(((m + 7) / 8).toInt())
            for (d in domains) {
                val (h1, h2) = Domains.hash2(d)
                for (i in 0 until k) {
                    val bit = Math.floorMod(h1 + i * h2, m)
                    val idx = (bit ushr 3).toInt()
                    bytes[idx] = (bytes[idx].toInt() or (1 shl (bit and 7).toInt())).toByte()
                }
            }
            val lost = clearKnown(bytes, m, k, domains, known)
            DataOutputStream(file.outputStream().buffered()).use { out ->
                out.writeInt(MAGIC)
                out.writeShort(FORMAT)
                out.writeShort(k)
                out.writeLong(m)
                out.writeLong(version)
                out.writeInt(domains.size)
                out.writeInt(0)
                out.write(bytes)
            }
            return lost
        }

        /**
         * Clears one bit for each [known] site that matches by accident: the bit that the fewest [domains] use.
         * Clearing bits never makes a new match. Returns how many [domains] no longer match.
         */
        private fun clearKnown(
            bytes: ByteArray,
            m: Long,
            k: Int,
            domains: Collection<String>,
            known: Collection<String>,
        ): Int {
            fun positions(name: String): LongArray {
                val (h1, h2) = Domains.hash2(name)
                return LongArray(k) { Math.floorMod(h1 + it * h2, m) }
            }

            fun isSet(bit: Long) = bytes[(bit ushr 3).toInt()].toInt() and (1 shl (bit and 7).toInt()) != 0

            val listed = domains as? Set<String> ?: domains.toHashSet()
            val wrong =
                known
                    .asSequence()
                    .filter { it !in listed }
                    .map(::positions)
                    .filter { it.all(::isSet) }
                    .toList()
            if (wrong.isEmpty()) return 0
            val users = HashMap<Long, Int>()
            wrong.forEach { bits -> bits.forEach { users[it] = 0 } }
            for (d in domains) positions(d).distinct().forEach { bit -> users.computeIfPresent(bit) { _, n -> n + 1 } }
            for (bits in wrong) {
                if (!bits.all(::isSet)) continue // an earlier site's bit already cleared this one
                val bit = bits.minBy { users.getValue(it) }
                val idx = (bit ushr 3).toInt()
                bytes[idx] = (bytes[idx].toInt() and (1 shl (bit and 7).toInt()).inv()).toByte()
            }
            return domains.count { d -> !positions(d).all(::isSet) }
        }

        /** Memory-maps a file. A broken file is an [IOException], never another error. */
        fun open(file: File): BloomFile =
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() > Int.MAX_VALUE) throw IOException("bloom file too large")
                parse(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()))
            }

        fun parse(bytes: ByteArray): BloomFile = parse(ByteBuffer.wrap(bytes))

        /**
         * Security check L7: zero lookups (k = 0) would call every site new, zero bits (m = 0) would crash the
         * website check, so the settings must be sane and fit the bytes exactly.
         */
        private fun parse(buf: ByteBuffer): BloomFile {
            buf.order(ByteOrder.BIG_ENDIAN)
            if (buf.capacity() < HEADER || buf.getInt(0) != MAGIC) throw IOException("not a Lelaps bloom file")
            if (buf.getShort(4).toInt() != FORMAT) throw IOException("unsupported bloom format")
            val k = buf.getShort(6).toInt() and 0xFFFF
            val m = buf.getLong(8)
            val version = buf.getLong(16)
            val count = buf.getInt(24)
            val bodyBits = (buf.capacity() - HEADER) * 8L
            if (k !in 1..MAX_K || m !in 1..bodyBits || count < 0) throw IOException("bad bloom settings")
            if (buf.capacity().toLong() != HEADER + (m + 7) / 8) throw IOException("bloom size mismatch")
            buf.position(HEADER)
            return BloomFile(buf.slice(), m, k, version, count)
        }
    }
}
