package eu.lelaps.core.lists

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer

/** Security check L7: a list file is refused when its counts or settings do not fit its bytes. */
class BrokenListFilesTest {
    private fun diffBytes(
        added: Int,
        removed: Int,
        hashes: LongArray,
    ): ByteArray =
        ByteBuffer
            .allocate(DIFF_HEADER + hashes.size * 8)
            .apply {
                putInt(ListDiff.MAGIC)
                putShort(ListKind.THREATS.code.toShort())
                putLong(1)
                putLong(2)
                putInt(added)
                putInt(removed)
                hashes.forEach { putLong(it) }
            }.array()

    private fun bloomBytes(
        format: Int = 1,
        k: Int = 3,
        bits: Long = 64,
        count: Int = 1,
        body: Int = ((bits + 7) / 8).toInt(),
    ): ByteArray =
        ByteBuffer
            .allocate(BloomFile.HEADER + body)
            .apply {
                putInt(BloomFile.MAGIC)
                putShort(format.toShort())
                putShort(k.toShort())
                putLong(bits)
                putLong(5)
                putInt(count)
                putInt(0)
            }.array()

    private fun setBytes(
        count: Int,
        body: Int,
    ): ByteArray =
        ByteBuffer
            .allocate(HashSetFile.HEADER + body)
            .apply {
                putInt(HashSetFile.MAGIC)
                putShort(HashSetFile.FORMAT.toShort())
                putShort(ListKind.THREATS.code.toShort())
                putInt(count)
                putLong(7)
            }.array()

    @Test
    fun `a diff with counts that do not fit its bytes is refused before anything is made`() {
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(Int.MAX_VALUE, 0, longArrayOf(1))) }
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(-1, 0, longArrayOf())) }
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(1, Int.MAX_VALUE, longArrayOf(1, 2))) }
        // Extra bytes after the hashes.
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(1, 0, longArrayOf(1, 2))) }
        assertThrows(IOException::class.java) { ListDiff.decode(ByteArray(3)) }
    }

    @Test
    fun `a diff whose hashes are not in order is refused`() {
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(2, 0, longArrayOf(9, 3))) }
        assertThrows(IOException::class.java) { ListDiff.decode(diffBytes(0, 2, longArrayOf(4, 4))) }
        val good = ListDiff.decode(diffBytes(2, 1, longArrayOf(3, 9, 5)))
        assertArrayEquals(longArrayOf(3, 9), good.added)
        assertArrayEquals(longArrayOf(5), good.removed)
    }

    @Test
    fun `a bloom file with zero, odd or too big settings is refused`() {
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(k = 0)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(k = -1)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(k = 1000)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(bits = 0)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(bits = -7, body = 0)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(format = 2)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(count = -1)) }
        assertThrows(IOException::class.java) { BloomFile.parse(bloomBytes(bits = 64, body = 9)) }
        val good = BloomFile.parse(bloomBytes())
        assertEquals(5L, good.version)
        // No bit is set, so nothing is in it.
        assertFalse(good.mightContain("example.com"))
    }

    @Test
    fun `a list file with a count that does not fit its size is refused`() {
        assertThrows(IOException::class.java) { HashSetFile.parse(setBytes(Int.MAX_VALUE, 8)) }
        assertThrows(IOException::class.java) { HashSetFile.parse(setBytes(-1, 0)) }
        assertThrows(IOException::class.java) { HashSetFile.parse(setBytes(2, 8)) }
        assertEquals(1, HashSetFile.parse(setBytes(1, 8)).count)
    }

    private companion object {
        const val DIFF_HEADER = 4 + 2 + 8 + 8 + 4 + 4
    }
}
