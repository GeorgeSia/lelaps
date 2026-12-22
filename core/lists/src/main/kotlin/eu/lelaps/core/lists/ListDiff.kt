package eu.lelaps.core.lists

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Daily diff between two versions of a [HashSetFile]. Small download instead of the full list.
 * Format: magic "LLPD" | kind u16 | base i64 | target i64 | added u32 | removed u32 | added i64[] | removed i64[].
 */
data class ListDiff(
    val kind: ListKind,
    val baseVersion: Long,
    val targetVersion: Long,
    val added: LongArray,
    val removed: LongArray,
) {
    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeShort(kind.code)
            out.writeLong(baseVersion)
            out.writeLong(targetVersion)
            out.writeInt(added.size)
            out.writeInt(removed.size)
            added.forEach(out::writeLong)
            removed.forEach(out::writeLong)
        }
        return bytes.toByteArray()
    }

    /** Applies this diff to [base]. Fails if versions do not match. */
    fun apply(base: HashSetFile): LongArray {
        if (base.version != baseVersion || base.kind != kind) throw IOException("diff does not match base list")
        return applyTo(base.toLongArray())
    }

    internal fun applyTo(base: LongArray): LongArray {
        val result = LongArray(base.size + added.size)
        var i = 0
        var a = 0
        var r = 0
        var n = 0
        while (i < base.size || a < added.size) {
            val next =
                when {
                    a >= added.size -> base[i++]
                    i >= base.size -> added[a++]
                    base[i] <= added[a] -> base[i++]
                    else -> added[a++]
                }
            while (r < removed.size && removed[r] < next) r++
            if (r < removed.size && removed[r] == next) continue
            if (n > 0 && result[n - 1] == next) continue
            result[n++] = next
        }
        return result.copyOf(n)
    }

    override fun equals(other: Any?) =
        other is ListDiff &&
            kind == other.kind &&
            baseVersion == other.baseVersion &&
            targetVersion == other.targetVersion &&
            added.contentEquals(other.added) &&
            removed.contentEquals(other.removed)

    override fun hashCode() = 31 * baseVersion.hashCode() + targetVersion.hashCode()

    companion object {
        const val MAGIC = 0x4C4C5044 // "LLPD"

        /** Both arrays must be sorted and unique. */
        fun between(
            kind: ListKind,
            baseVersion: Long,
            base: LongArray,
            targetVersion: Long,
            target: LongArray,
        ): ListDiff {
            val added = ArrayList<Long>()
            val removed = ArrayList<Long>()
            var i = 0
            var j = 0
            while (i < base.size || j < target.size) {
                when {
                    j >= target.size -> removed += base[i++]
                    i >= base.size -> added += target[j++]
                    base[i] == target[j] -> {
                        i++
                        j++
                    }
                    base[i] < target[j] -> removed += base[i++]
                    else -> added += target[j++]
                }
            }
            return ListDiff(kind, baseVersion, targetVersion, added.toLongArray(), removed.toLongArray())
        }

        /** Size of the part before the hashes. */
        private const val HEADER = 4 + 2 + 8 + 8 + 4 + 4

        /**
         * Reads a diff. A broken file is an [IOException]: the counts must fit the bytes exactly and the hashes
         * must be in order (security check L7), so a bad count never makes a huge array.
         */
        fun decode(bytes: ByteArray): ListDiff =
            DataInputStream(bytes.inputStream()).use { input ->
                if (input.readInt() != MAGIC) throw IOException("not a Lelaps diff")
                val kind = ListKind.of(input.readShort().toInt()) ?: throw IOException("unknown kind")
                val base = input.readLong()
                val target = input.readLong()
                val addCount = input.readInt()
                val removeCount = input.readInt()
                if (addCount < 0 ||
                    removeCount < 0 ||
                    bytes.size.toLong() != HEADER + 8L * (addCount + removeCount.toLong())
                ) {
                    throw IOException("diff size mismatch")
                }
                val added = LongArray(addCount) { input.readLong() }
                val removed = LongArray(removeCount) { input.readLong() }
                if (!added.isSortedUnique() || !removed.isSortedUnique()) throw IOException("diff not in order")
                ListDiff(kind, base, target, added, removed)
            }

        private fun LongArray.isSortedUnique(): Boolean = (1 until size).all { this[it - 1] < this[it] }
    }
}
