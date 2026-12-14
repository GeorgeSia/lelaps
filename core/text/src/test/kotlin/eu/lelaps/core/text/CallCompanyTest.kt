package eu.lelaps.core.text

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Phase 23.4: a risky message that names or copies a company → "Call <company> yourself at <number>". */
class CallCompanyTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())

    // Test phones, so the test does not depend on the real numbers in the pack.
    private val phones = mapOf("ΔΕΗ" to "800 900 1000", "Eurobank" to "210 9555000", "ΕΛΤΑ" to "212 0000 800")
    private val brands =
        region.brands.map { b -> b.copy(phone = phones[b.name]) } + global.brands.map { it.copy(phone = null) }
    private val check =
        MessageCheck(
            LinkChecker({ LinkContext(brands = brands, riskyTlds = global.riskyTlds.toSet()) }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(brands),
            homeCountry = "GR",
        )

    private fun result(
        text: String,
        sender: String? = null,
    ) = runBlocking { check.check(text, sender) }

    @Test
    fun `a company named in a risky message gives its official number`() {
        val r = result("ΔΕΗ: εξοφλήστε 87,40€ στο LT12 1000 0111 0100 1000 σήμερα.", "+306912345678")
        assertEquals(RiskLevel.DANGER, r.verdict.level)
        assertEquals(UserAction.CALL_COMPANY, r.verdict.action)
        assertEquals("ΔΕΗ", r.company?.name)
        assertEquals("800 900 1000", r.company?.phone)
    }

    @Test
    fun `the sender name wins over a company named in the text`() {
        val r = result("Η κάρτα σας μπλοκαρίστηκε. Επαληθεύστε τα στοιχεία σας. Δεν σχετίζεται με τη ΔΕΗ.", "Eurobank")
        assertEquals("Eurobank", r.company?.name)
        assertEquals(UserAction.CALL_COMPANY, r.verdict.action)
    }

    @Test
    fun `a look-alike company link names the company`() {
        val r = result("Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,99€: https://elta-paradosi.top/gr", "+639171234567")
        assertEquals("ΕΛΤΑ", r.company?.name)
        assertEquals(UserAction.CALL_COMPANY, r.verdict.action)
    }

    @Test
    fun `safe messages, companies without a number and messages without a company keep their action`() {
        val safe = result("Ο λογαριασμός ρεύματος ΔΕΗ του μήνα είναι 54,20€ και λήγει στις 30/11.", "ΔΕΗ")
        assertEquals(RiskLevel.SAFE, safe.verdict.level)
        assertNull(safe.company)
        val noPhone = result("Αγόρασε 2 κάρτες Paysafecard και στείλε μου τους κωδικούς. Skroutz", "+306912345678")
        assertEquals(UserAction.DO_NOT_PAY, noPhone.verdict.action)
        val family = result("Μαμά χάλασε το κινητό μου, νέο νούμερο. Στείλε μου 300€", "+306912345678")
        assertNull(family.company)
        assertEquals(RiskLevel.DANGER, family.verdict.level)
    }

    @Test
    fun `a company named in passing by another named sender is not the one to call`() {
        // The sender is a shop we do not know; ΔΕΗ is only one of the prizes. Calling ΔΕΗ would be wrong.
        val r =
            result(
                "Συγχαρητήρια! Κερδίσατε δωροεπιταγή ΔΕΗ 100€. Πατήστε https://lucky-gift.top για παραλαβή.",
                "LuckyShop",
            )
        assertEquals(RiskLevel.DANGER, r.verdict.level)
        assertNull(r.company)
        assertEquals(UserAction.DO_NOT_TAP_LINK, r.verdict.action)
    }

    @Test
    fun `a company named by a phone number or in pasted text is still the one to call`() {
        val text = "ΔΕΗ: εξοφλήστε 87,40€ στο LT12 1000 0111 0100 1000 σήμερα."
        assertEquals("ΔΕΗ", result(text, null).company?.name)
        assertEquals("ΔΕΗ", result(text, "+306912345678").company?.name)
    }
}
