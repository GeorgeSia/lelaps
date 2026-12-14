package eu.lelaps.feature.calls

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.Contacts
import eu.lelaps.core.rules.GlobalPack
import eu.lelaps.core.rules.RegionPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberRulesTest {
    private val gr =
        RegionPack(
            type = "region",
            country = "GR",
            version = 1,
            issuedAt = "",
            callingCode = "+30",
            languages = listOf("el"),
            premiumPrefixes = listOf("+30901", "+30909"),
            contacts = Contacts(Contact(mapOf("en" to "Police"), "100")),
        )
    private val global =
        GlobalPack(type = "global", version = 1, issuedAt = "", wangiriCallingCodes = listOf("+216", "+375"))

    private fun check(
        raw: String,
        reported: Boolean = false,
    ) = NumberRules.check(NumberRules.normalize(raw, "GR")!!, gr, global, reported)

    @Test
    fun `local greek mobile is normalized and safe`() {
        val n = NumberRules.normalize("6912345678", "gr")!!
        assertEquals("+306912345678", n.e164)
        assertEquals("+30", n.callingCode)
        assertEquals(RiskLevel.SAFE, check("6912345678").level)
    }

    @Test
    fun `phone without a pack uses its own calling code`() {
        // Belarus has no pack: a Belarusian phone must not warn about calls from its own country.
        val home = NumberRules.normalize("+375291234567", "BY")!!
        assertEquals(RiskLevel.SAFE, NumberRules.check(home, null, global, false, ownCallingCode = "+375").level)
        val abroad = NumberRules.normalize("+21620123456", "DE")!!
        assertEquals(RiskLevel.CAUTION, NumberRules.check(abroad, null, global, false, ownCallingCode = "+49").level)
    }

    @Test
    fun `german local number is read as german`() {
        assertEquals("+4915123456789", NumberRules.normalize("0151 23456789", "DE")!!.e164)
    }

    @Test
    fun `premium rate is danger`() {
        val v = check("9011234567")
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(listOf(ReasonCode.CALL_PREMIUM_RATE), v.reasons)
    }

    @Test
    fun `wangiri country is caution`() {
        assertEquals(RiskLevel.CAUTION, check("+21620123456").level)
        assertEquals(RiskLevel.CAUTION, check("00375291234567").level)
    }

    @Test
    fun `reported number is danger`() {
        assertEquals(ReasonCode.CALL_USER_REPORTED, check("+306912345678", reported = true).reasons.single())
    }

    @Test
    fun `garbage is not a number`() {
        assertNull(NumberRules.normalize("abc", "GR"))
        assertNull(NumberRules.normalize(null, "GR"))
    }

    @Test
    fun `display is international format`() {
        assertEquals("+30 691 234 5678", NumberRules.display("+306912345678"))
    }
}
