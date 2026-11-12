package eu.lelaps.core.community

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListingRulesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 400 * day

    private fun r(
        who: String,
        reason: Reason,
        daysAgo: Long = 1,
        company: String? = null,
    ) = StoredReport(who, reason, company, now - daysAgo * day)

    @Test
    fun `three different phones saying scam put the number on the list`() {
        val l = ListingRules.listing(listOf(r("a", Reason.SCAM), r("b", Reason.SCAM), r("c", Reason.SCAM)), now)!!
        assertEquals(Reason.SCAM, l.reason)
    }

    @Test
    fun `the same phone reporting three times counts once`() {
        val reports = listOf(r("a", Reason.SCAM), r("a", Reason.SCAM, 2), r("a", Reason.SCAM, 3))
        assertNull(ListingRules.listing(reports, now))
    }

    @Test
    fun `sales calls need five phones`() {
        val four = (1..4).map { r("p$it", Reason.SALES) }
        assertNull(ListingRules.listing(four, now))
        assertEquals(Reason.SALES, ListingRules.listing(four + r("p5", Reason.SALES), now)!!.reason)
    }

    @Test
    fun `reason is the one most phones chose`() {
        val reports = (1..3).map { r("s$it", Reason.SCAM) } + (1..4).map { r("x$it", Reason.SALES) }
        assertEquals(Reason.SALES, ListingRules.listing(reports, now)!!.reason)
    }

    @Test
    fun `on a tie the scam reason wins`() {
        val reports = (1..3).map { r("s$it", Reason.SCAM) } + (1..3).map { r("x$it", Reason.OTHER) }
        assertEquals(Reason.SCAM, ListingRules.listing(reports, now)!!.reason)
    }

    @Test
    fun `a phone that changed its mind counts with its latest reason`() {
        val reports =
            listOf(r("a", Reason.SALES, 10), r("a", Reason.SCAM, 1), r("b", Reason.SCAM), r("c", Reason.SCAM))
        assertEquals(Reason.SCAM, ListingRules.listing(reports, now)!!.reason)
    }

    @Test
    fun `reports older than one year do not count`() {
        val reports = listOf(r("a", Reason.SCAM, 366), r("b", Reason.SCAM), r("c", Reason.SCAM))
        assertNull(ListingRules.listing(reports, now))
    }

    @Test
    fun `entry expires one year after the last report`() {
        val reports = listOf(r("a", Reason.SCAM, 30), r("b", Reason.SCAM, 20), r("c", Reason.SCAM, 10))
        assertEquals(now - 10 * day + 365 * day, ListingRules.listing(reports, now)!!.expiresAt)
    }

    @Test
    fun `company name shows only when approved and chosen most`() {
        val reports =
            (1..3).map { r("c$it", Reason.COMPANY, company = "Cosmote") } +
                (1..2).map { r("d$it", Reason.COMPANY, company = "Bad words") }
        assertEquals("Cosmote", ListingRules.listing(reports, now, approvedNames = setOf("cosmote"))!!.company)
        assertNull(ListingRules.listing(reports, now, approvedNames = emptySet())!!.company)
    }

    @Test
    fun `protected numbers are never listed`() {
        val reports = (1..10).map { r("p$it", Reason.SCAM) }
        assertNull(ListingRules.listing(reports, now, isProtected = true))
    }
}
