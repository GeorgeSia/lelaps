package eu.lelaps.core.community

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/** One number on a downloaded shared list. */
data class ListEntry(
    val number: String,
    val reason: Reason,
    val company: String?,
)

/**
 * Shared number list, exact and kept on the phone (offline, binary search, microseconds).
 *
 * File: "LNL1", version (8 bytes), company names (count + UTF-8 strings), entry count,
 * entries sorted by number as (gap to previous number, label) varints, CRC32 (4 bytes).
 * Number = E.164 digits as a Long. Label = company index * 4 + reason code (0 = no company).
 */
class NumberList private constructor(
    val version: Long,
    private val numbers: LongArray,
    private val labels: IntArray,
    private val names: List<String>,
) {
    val size: Int get() = numbers.size

    fun find(e164: String): ListEntry? {
        val key = toLong(e164) ?: return null
        val i = numbers.binarySearch(key)
        if (i < 0) return null
        val label = labels[i]
        val reason = Reason.ofCode(label and REASON_MASK) ?: return null
        val company = (label shr REASON_BITS).takeIf { it > 0 }?.let { names.getOrNull(it - 1) }
        return ListEntry(e164, reason, company)
    }

    companion object {
        private val MAGIC = "LNL1".encodeToByteArray()
        private const val REASON_BITS = 2
        private const val REASON_MASK = 3
        private const val CRC_BYTES = 4
        private const val MAX_DIGITS = 15

        fun nationalFile(countryCode: Int): String = "numbers-$countryCode.bin"

        fun abroadFile(region: String): String = "numbers-abroad-${region.uppercase()}.bin"

        fun write(
            version: Long,
            entries: List<ListEntry>,
        ): ByteArray {
            val sorted =
                entries
                    .mapNotNull { e -> toLong(e.number)?.let { it to e } }
                    .distinctBy { it.first }
                    .sortedBy { it.first }
            val names = sorted.mapNotNull { it.second.company }.distinct()
            val index = names.withIndex().associate { it.value to it.index + 1 }
            val out = ByteArrayOutputStream()
            out.write(MAGIC)
            repeat(8) { out.write((version shr (56 - 8 * it)).toInt() and 0xFF) }
            writeVarint(out, names.size.toLong())
            names.forEach { n ->
                val b = n.encodeToByteArray()
                writeVarint(out, b.size.toLong())
                out.write(b)
            }
            writeVarint(out, sorted.size.toLong())
            var previous = 0L
            sorted.forEach { (number, e) ->
                writeVarint(out, number - previous)
                previous = number
                val company = e.company?.let { index.getValue(it) } ?: 0
                writeVarint(out, (company.toLong() shl REASON_BITS) or e.reason.code.toLong())
            }
            val crc = CRC32().apply { update(out.toByteArray()) }.value
            repeat(CRC_BYTES) { out.write((crc shr (24 - 8 * it)).toInt() and 0xFF) }
            return out.toByteArray()
        }

        fun parse(bytes: ByteArray): Outcome<NumberList> {
            if (bytes.size < MAGIC.size + 8 + CRC_BYTES) return Outcome.Failure(AppError.Parse("list too short"))
            val body = bytes.size - CRC_BYTES
            val crc = CRC32().apply { update(bytes, 0, body) }.value
            var stored = 0L
            for (i in 0 until CRC_BYTES) stored = (stored shl 8) or (bytes[body + i].toLong() and 0xFF)
            if (crc != stored) return Outcome.Failure(AppError.Parse("list checksum"))
            if (!bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
                return Outcome.Failure(AppError.Parse("not a number list"))
            }
            return try {
                val r = Reader(bytes, MAGIC.size, body)
                var version = 0L
                repeat(8) { version = (version shl 8) or (r.byte().toLong() and 0xFF) }
                val names = List(r.count()) { r.bytes(r.count()).decodeToString() }
                val n = r.count()
                val numbers = LongArray(n)
                val labels = IntArray(n)
                var previous = 0L
                for (i in 0 until n) {
                    previous += r.varint()
                    numbers[i] = previous
                    labels[i] = r.varint().toInt()
                }
                if (r.pos != body) return Outcome.Failure(AppError.Parse("list has extra bytes"))
                Outcome.Success(NumberList(version, numbers, labels, names))
            } catch (e: IndexOutOfBoundsException) {
                Outcome.Failure(AppError.Parse("list cut short", e))
            }
        }

        internal fun toLong(e164: String): Long? {
            if (!e164.startsWith("+")) return null
            val digits = e164.substring(1)
            if (digits.isEmpty() || digits.length > MAX_DIGITS || !digits.all { it in '0'..'9' }) return null
            return digits.toLong()
        }

        private fun writeVarint(
            out: ByteArrayOutputStream,
            value: Long,
        ) {
            var v = value
            while (v and 0x7FL.inv() != 0L) {
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
            out.write(v.toInt())
        }
    }

    private class Reader(
        private val b: ByteArray,
        var pos: Int,
        private val end: Int,
    ) {
        fun byte(): Byte {
            if (pos >= end) throw IndexOutOfBoundsException("end")
            return b[pos++]
        }

        fun bytes(n: Int): ByteArray {
            if (n < 0 || pos + n > end) throw IndexOutOfBoundsException("end")
            return b.copyOfRange(pos, pos + n).also { pos += n }
        }

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val x = byte().toLong() and 0xFF
                result = result or ((x and 0x7F) shl shift)
                if (x and 0x80 == 0L) return result
                shift += 7
                if (shift > 63) throw IndexOutOfBoundsException("varint")
            }
        }

        fun count(): Int {
            val v = varint()
            if (v < 0 || v > end) throw IndexOutOfBoundsException("count")
            return v.toInt()
        }
    }
}
