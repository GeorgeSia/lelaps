package eu.lelaps.core.lists

import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Kinds of list files. Stored in the header. */
enum class ListKind(
    val code: Int,
) {
    THREATS(1),
    TRACKERS(2),
    SHORTENERS(3),
    CUSTOM(4),
    APK_MALWARE(5),

    /** Servers of paid spyware (Phase 32). */
    SPYWARE(6),

    /** Paid spyware apps: [AppKeys] entries (Phase 32). */
    SPYWARE_APPS(7),

    /** Stalkerware apps: [AppKeys] entries (Phase 32). */
    STALKERWARE_APPS(8),
    ;

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

/**
 * Sorted 64-bit hash set file.
 * Header (32 bytes, big endian): magic "LLPS" | format u16 | kind u16 | count u32 | version i64 | reserved 12.
 * Body: count x i64, sorted ascending, no duplicates.
 */
class HashSetFile private constructor(
    private val body: ByteBuffer,
    val kind: ListKind,
    val count: Int,
    val version: Long,
) {
    fun containsHash(hash: Long): Boolean {
        var lo = 0
        var hi = count - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val v = body.getLong(mid * 8)
            when {
                v < hash -> lo = mid + 1
                v > hash -> hi = mid - 1
                else -> return true
            }
        }
        return false
    }

    /** Copies all hashes (for diffs). */
    fun toLongArray(): LongArray = LongArray(count) { body.getLong(it * 8) }

    companion object {
        const val MAGIC = 0x4C4C5053 // "LLPS"
        const val FORMAT = 1
        const val HEADER = 32

        fun write(
            out: OutputStream,
            kind: ListKind,
            version: Long,
            sortedUnique: LongArray,
        ) {
            val data = DataOutputStream(out.buffered())
            data.writeInt(MAGIC)
            data.writeShort(FORMAT)
            data.writeShort(kind.code)
            data.writeInt(sortedUnique.size)
            data.writeLong(version)
            data.write(ByteArray(HEADER - 20))
            sortedUnique.forEach(data::writeLong)
            data.flush()
        }

        fun write(
            file: File,
            kind: ListKind,
            version: Long,
            sortedUnique: LongArray,
        ) = file.outputStream().use { write(it, kind, version, sortedUnique) }

        /** Hashes, sorts and dedupes domains. */
        fun hashesOf(domains: Collection<String>): LongArray {
            val arr = LongArray(domains.size)
            var i = 0
            for (d in domains) arr[i++] = Domains.hash(d)
            arr.sort()
            return dedupeSorted(arr)
        }

        fun dedupeSorted(sorted: LongArray): LongArray {
            if (sorted.isEmpty()) return sorted
            var n = 1
            for (i in 1 until sorted.size) if (sorted[i] != sorted[n - 1]) sorted[n++] = sorted[i]
            return if (n == sorted.size) sorted else sorted.copyOf(n)
        }

        /** Memory-maps a file. Fast and uses little heap (good for the phone). A broken file is an [IOException]. */
        fun open(file: File): HashSetFile =
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() > Int.MAX_VALUE) throw IOException("list file too large")
                val buf = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
                parse(buf)
            }

        fun parse(bytes: ByteArray): HashSetFile = parse(ByteBuffer.wrap(bytes))

        private fun parse(buf: ByteBuffer): HashSetFile {
            buf.order(ByteOrder.BIG_ENDIAN)
            if (buf.capacity() < HEADER || buf.getInt(0) != MAGIC) throw IOException("not a Lelaps list file")
            val format = buf.getShort(4).toInt()
            if (format != FORMAT) throw IOException("unsupported list format $format")
            val kind = ListKind.of(buf.getShort(6).toInt()) ?: throw IOException("unknown list kind")
            val count = buf.getInt(8)
            val version = buf.getLong(12)
            // The count must fit the bytes exactly (security check L7): a bad count never reads past the file.
            if (count < 0 ||
                buf.capacity().toLong() != HEADER + count * 8L
            ) {
                throw IOException("list file size mismatch")
            }
            buf.position(HEADER)
            val body = buf.slice().order(ByteOrder.BIG_ENDIAN)
            return HashSetFile(body, kind, count, version)
        }
    }
}

/** A set of domains with parent matching: blocking "evil.com" also blocks "x.evil.com". */
interface DomainSet {
    fun containsExact(normalized: String): Boolean

    /** Both sets as one (e.g. threats and spyware servers for links in messages, Phase 32). */
    infix fun or(other: DomainSet): DomainSet {
        val self = this
        return object : DomainSet {
            override fun containsExact(normalized: String) =
                self.containsExact(normalized) || other.containsExact(normalized)
        }
    }

    /** Returns the matching entry (the domain or a parent), or null. */
    fun match(normalized: String): String? = Domains.withParents(normalized).firstOrNull { containsExact(it) }

    companion object {
        val EMPTY =
            object : DomainSet {
                override fun containsExact(normalized: String) = false
            }

        fun of(domains: Set<String>): DomainSet =
            object : DomainSet {
                private val set = domains.mapNotNull { Domains.normalize(it) }.toHashSet()

                override fun containsExact(normalized: String) = normalized in set
            }
    }
}

fun HashSetFile.asDomainSet(): DomainSet =
    object : DomainSet {
        override fun containsExact(normalized: String) = containsHash(Domains.hash(normalized))
    }
