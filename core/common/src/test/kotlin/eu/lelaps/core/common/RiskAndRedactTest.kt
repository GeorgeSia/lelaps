package eu.lelaps.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RiskAndRedactTest {
    @Test
    fun `combine picks highest level and merges reasons`() {
        val v =
            listOf(
                Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_NEW_DOMAIN), UserAction.DO_NOT_TAP_LINK),
                Verdict(RiskLevel.DANGER, listOf(ReasonCode.LINK_ON_BLOCKLIST), UserAction.DELETE_MESSAGE),
                Verdict.SAFE,
            ).combine()
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(UserAction.DELETE_MESSAGE, v.action)
        assertEquals(listOf(ReasonCode.LINK_NEW_DOMAIN, ReasonCode.LINK_ON_BLOCKLIST), v.reasons)
    }

    @Test
    fun `combine of empty list is safe`() {
        assertEquals(Verdict.SAFE, emptyList<Verdict>().combine())
    }

    @Test
    fun `phone redaction hides middle digits`() {
        val redacted = Redact.phone("+306912345678")
        assertEquals("+30********78", redacted)
        assertFalse(redacted.contains("69123456"))
    }

    @Test
    fun `url redaction keeps host only`() {
        assertEquals("evil.example", Redact.url("https://user@evil.example/login?id=1#x"))
        assertEquals("bank.gr", Redact.url("bank.gr/path"))
    }

    @Test
    fun `text redaction keeps only length`() {
        assertEquals("<text 5 chars>", Redact.text("hello"))
    }
}
