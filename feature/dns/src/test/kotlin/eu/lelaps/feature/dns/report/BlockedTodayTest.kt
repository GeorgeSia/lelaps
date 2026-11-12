package eu.lelaps.feature.dns.report

import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.DomainStat
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockedTodayTest {
    private fun row(
        pkg: String,
        domain: String,
        count: Int,
        category: DomainCategory = DomainCategory.TRACKER,
    ) = DomainStat(20261112, pkg, domain, category, count)

    @Test
    fun `same address from several apps is listed once with the total (QA B8)`() {
        val list =
            BlockedToday.merge(
                listOf(row("a", "x.com", 2), row("b", "x.com", 3), row("a", "y.com", 1)),
                limit = 30,
            )
        assertEquals(listOf("x.com" to 5, "y.com" to 1), list.map { it.domain to it.count })
    }

    @Test
    fun `apps blocked from the internet are not listed, and the list is cut`() {
        val list =
            BlockedToday.merge(
                listOf(row("a", "x.com", 9, DomainCategory.APP_BLOCKED), row("a", "y.com", 2), row("a", "z.com", 1)),
                limit = 1,
            )
        assertEquals(listOf("y.com"), list.map { it.domain })
    }
}
