package eu.lelaps.core.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ListVersionTest {
    @Test
    fun `list version is the build hour, so it gives the build day`() {
        assertEquals(LocalDate.of(2026, 11, 10), ListVersion.date(2026111006))
    }

    @Test
    fun `no list or a strange number gives no date`() {
        assertNull(ListVersion.date(0))
        assertNull(ListVersion.date(42))
        assertNull(ListVersion.date(2026139906))
    }

    @Test
    fun `lists older than three days are called old`() {
        val today = LocalDate.of(2026, 12, 22)
        assertNull(ListVersion.staleDays(2026122203, today))
        assertNull(ListVersion.staleDays(2026121923, today))
        assertEquals(4L, ListVersion.staleDays(2026121801, today))
        assertEquals(10L, ListVersion.staleDays(2026121205, today))
        // A phone clock set in the past never makes lists "old"; no list date gives no warning.
        assertNull(ListVersion.staleDays(2026122203, LocalDate.of(2026, 1, 1)))
        assertNull(ListVersion.staleDays(0, today))
    }
}
