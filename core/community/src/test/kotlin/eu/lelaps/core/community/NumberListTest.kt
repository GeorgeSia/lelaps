package eu.lelaps.core.community

import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NumberListTest {
    private val entries =
        listOf(
            ListEntry("+306912345678", Reason.SCAM, null),
            ListEntry("+302101234567", Reason.COMPANY, "Cosmote"),
            ListEntry("+306998887776", Reason.SALES, null),
            ListEntry("+2250700000000", Reason.OTHER, null),
        )

    private fun list(e: List<ListEntry> = entries) =
        (NumberList.parse(NumberList.write(2026111215, e)) as Outcome.Success).value

    @Test
    fun `finds listed numbers with reason and company`() {
        val l = list()
        assertEquals(Reason.SCAM, l.find("+306912345678")!!.reason)
        assertEquals("Cosmote", l.find("+302101234567")!!.company)
        assertEquals(Reason.OTHER, l.find("+2250700000000")!!.reason)
        assertEquals(2026111215, l.version)
        assertEquals(4, l.size)
    }

    @Test
    fun `a number not on the list gives nothing`() {
        assertNull(list().find("+306912345679"))
        assertNull(list().find("not a number"))
    }

    @Test
    fun `empty list works`() {
        assertNull(list(emptyList()).find("+306912345678"))
    }

    @Test
    fun `broken file is refused`() {
        assertTrue(NumberList.parse(byteArrayOf(1, 2, 3)) is Outcome.Failure)
        val good = NumberList.write(1, entries)
        assertTrue(NumberList.parse(good.copyOf(good.size - 3)) is Outcome.Failure)
    }

    @Test
    fun `twenty thousand numbers take under five bytes each`() {
        val rnd = Random(7)
        val many =
            (1..20_000)
                .map { ListEntry("+3069" + rnd.nextInt(10_000_000, 99_999_999), Reason.SCAM, null) }
                .distinctBy { it.number }
        val bytes = NumberList.write(1, many)
        assertTrue("size ${bytes.size}", bytes.size < many.size * 5)
        val l = (NumberList.parse(bytes) as Outcome.Success).value
        assertTrue(many.all { l.find(it.number) != null })
    }

    @Test
    fun `file names follow the country`() {
        assertEquals("numbers-30.bin", NumberList.nationalFile(30))
        assertEquals("numbers-abroad-GR.bin", NumberList.abroadFile("gr"))
    }
}
