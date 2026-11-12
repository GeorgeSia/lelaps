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
}
