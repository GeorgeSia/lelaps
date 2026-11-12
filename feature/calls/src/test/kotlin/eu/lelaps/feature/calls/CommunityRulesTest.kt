package eu.lelaps.feature.calls

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.Reason
import eu.lelaps.core.data.db.CommunityStatus
import eu.lelaps.core.data.settings.CallResponse
import eu.lelaps.core.data.settings.ResponseSettings
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.Contacts
import eu.lelaps.core.rules.GlobalPack
import eu.lelaps.core.rules.RegionPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityRulesTest {
    private val gr =
        RegionPack(
            type = "region",
            country = "GR",
            version = 1,
            issuedAt = "",
            callingCode = "+30",
            languages = listOf("el"),
            premiumPrefixes = listOf("+30901"),
            contacts = Contacts(Contact(mapOf("en" to "Police"), "100")),
        )
    private val global = GlobalPack(type = "global", version = 1, issuedAt = "", wangiriCallingCodes = listOf("+216"))

    private fun check(
        raw: String,
        shared: Reason? = null,
        reported: Boolean = false,
    ) = NumberRules.check(
        NumberRules.normalize(raw, "GR")!!,
        gr,
        global,
        reported,
        shared?.let { ListEntry("+30$raw", it, null) },
    )

    @Test
    fun `scam on the shared list is a known scam call`() {
        val v = check("6912345678", Reason.SCAM)
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(listOf(ReasonCode.CALL_SHARED_LIST), v.reasons)
    }

    @Test
    fun `sales, company and other on the shared list are unwanted calls`() {
        listOf(Reason.SALES, Reason.COMPANY, Reason.OTHER).forEach {
            val v = check("6912345678", it)
            assertEquals(RiskLevel.CAUTION, v.level)
            assertEquals(listOf(ReasonCode.CALL_SHARED_UNWANTED), v.reasons)
        }
    }

    @Test
    fun `your own report and premium numbers come first`() {
        assertEquals(listOf(ReasonCode.CALL_USER_REPORTED), check("6912345678", Reason.SALES, reported = true).reasons)
        assertEquals(listOf(ReasonCode.CALL_PREMIUM_RATE), check("9011234567", Reason.SALES).reasons)
    }

    @Test
    fun `each kind of call follows its own setting`() {
        val s =
            ResponseSettings(
                knownScamCall = CallResponse.BLOCK,
                suspiciousCall = CallResponse.NOTIFY,
                unwantedCall = CallResponse.SILENCE_AND_NOTIFY,
            )
        assertEquals(CallResponse.BLOCK, CallChoice.pick(check("6912345678", Reason.SCAM), s))
        assertEquals(CallResponse.SILENCE_AND_NOTIFY, CallChoice.pick(check("6912345678", Reason.SALES), s))
        assertEquals(CallResponse.NOTIFY, CallChoice.pick(check("+21620123456"), s))
    }

    @Test
    fun `unwanted calls ring and warn by default`() {
        assertEquals(CallResponse.NOTIFY, ResponseSettings().unwantedCall)
    }

    @Test
    fun `server answers decide what happens to a report`() {
        assertEquals(SendResult.SENT, SendResult.of(202))
        assertEquals(SendResult.REFUSED, SendResult.of(400))
        assertEquals(SendResult.REFUSED, SendResult.of(401))
        assertEquals(SendResult.LATER, SendResult.of(429))
        assertEquals(SendResult.LATER, SendResult.of(503))
    }

    @Test
    fun `only numbers that called this phone can be shared, once`() {
        val called = setOf("+306912345678")
        assertTrue(CommunityShare.canShare("+306912345678", called, null))
        assertFalse(CommunityShare.canShare("+306900000000", called, null))
        assertFalse(CommunityShare.canShare("+306912345678", called, CommunityStatus.SENT))
        assertFalse(CommunityShare.canShare("+306912345678", called, CommunityStatus.PENDING))
        assertTrue(CommunityShare.canShare("+306912345678", called, CommunityStatus.FAILED))
    }

    @Test
    fun `typed company name is kept only for the company reason`() {
        assertEquals("Cosmote", CommunityShare.company(Reason.COMPANY, "  Cosmote "))
        assertNull(CommunityShare.company(Reason.COMPANY, "   "))
        assertNull(CommunityShare.company(Reason.SALES, "Cosmote"))
    }
}
