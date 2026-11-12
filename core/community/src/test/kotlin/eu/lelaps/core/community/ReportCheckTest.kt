package eu.lelaps.core.community

import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportCheckTest {
    private fun req(
        number: String = "+306912345678",
        reason: Reason = Reason.SCAM,
        company: String? = null,
        country: String = "GR",
        appId: String = "6f1c2a0e-6c4b-4d7e-9c1e-0a2b3c4d5e6f",
    ) = ReportRequest(number, reason, company, country, appId)

    @Test
    fun `a normal report passes`() {
        assertTrue(ReportCheck.check(req()) is Outcome.Success)
    }

    @Test
    fun `numbers must be full international numbers`() {
        listOf("6912345678", "+30", "+0123456789", "+30 691 234", "+30691234567890123", "112").forEach {
            assertTrue(it, ReportCheck.check(req(number = it)) is Outcome.Failure)
        }
    }

    @Test
    fun `company name only with the company reason`() {
        assertTrue(ReportCheck.check(req(reason = Reason.SCAM, company = "Cosmote")) is Outcome.Failure)
        assertTrue(ReportCheck.check(req(reason = Reason.COMPANY, company = "Cosmote")) is Outcome.Success)
    }

    @Test
    fun `company names are short plain text`() {
        assertTrue(ReportCheck.check(req(reason = Reason.COMPANY, company = "x".repeat(41))) is Outcome.Failure)
        assertTrue(ReportCheck.check(req(reason = Reason.COMPANY, company = "<script>")) is Outcome.Failure)
        assertTrue(ReportCheck.check(req(reason = Reason.COMPANY, company = "ΔΕΗ")) is Outcome.Success)
        assertTrue(ReportCheck.check(req(reason = Reason.COMPANY, company = "AT&T Inc.")) is Outcome.Success)
    }

    @Test
    fun `company names are tidied`() {
        assertEquals("Cosmote", ReportCheck.tidyName("  Cosmote  "))
        assertEquals("Nova TV", ReportCheck.tidyName("Nova   TV"))
    }

    @Test
    fun `country and app id must look right`() {
        assertTrue(ReportCheck.check(req(country = "Greece")) is Outcome.Failure)
        assertTrue(ReportCheck.check(req(appId = "me@example.com")) is Outcome.Failure)
    }

    @Test
    fun `request hash is stable and covers every field`() {
        val a = req()
        assertEquals(a.requestHash(), req().requestHash())
        assertNotEquals(a.requestHash(), req(reason = Reason.SALES).requestHash())
        assertNotEquals(a.requestHash(), req(number = "+306912345679").requestHash())
        assertNotEquals(a.requestHash(), req(appId = "00000000-6c4b-4d7e-9c1e-0a2b3c4d5e6f").requestHash())
        assertEquals(64, a.requestHash().length)
    }

    @Test
    fun `short numbers and operator-added numbers are protected`() {
        assertTrue(ProtectedNumbers.isProtected("+30112", emptySet()))
        assertTrue(ProtectedNumbers.isProtected("+302101234567", setOf("+302101234567")))
        assertFalse(ProtectedNumbers.isProtected("+306912345678", emptySet()))
    }
}
