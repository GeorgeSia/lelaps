package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Phase 23.3: bank account numbers (IBAN) in messages. */
class IbanTest {
    @Test
    fun `finds valid IBANs with or without spaces and returns their country`() {
        assertEquals(listOf("GR"), Iban.countries("Πληρωμή στο GR16 0110 1250 0000 0001 2300 695 σήμερα"))
        assertEquals(listOf("LT"), Iban.countries("iban: LT121000011101001000."))
        assertEquals(listOf("DE", "LT"), Iban.countries("DE89 3704 0044 0532 0130 00 or lt12 1000 0111 0100 1000"))
    }

    @Test
    fun `ignores wrong check digits, unknown countries and plain numbers`() {
        assertEquals(emptyList<String>(), Iban.countries("GR17 0110 1250 0000 0001 2300 695"))
        assertEquals(emptyList<String>(), Iban.countries("XX12 1000 0111 0100 1000"))
        assertEquals(emptyList<String>(), Iban.countries("Ο κωδικός σας είναι 12 1000 0111 0100 1000"))
        assertEquals(emptyList<String>(), Iban.countries("AB12CD"))
    }

    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val brands = region.brands + global.brands
    private val check =
        MessageCheck(
            LinkChecker({ LinkContext(brands = brands, riskyTlds = global.riskyTlds.toSet()) }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(brands),
            homeCountry = "GR",
        )

    private fun verdict(
        text: String,
        sender: String? = null,
    ) = runBlocking { check.check(text, sender).verdict }

    private val lt = "LT12 1000 0111 0100 1000"
    private val gr = "GR16 0110 1250 0000 0001 2300 695"

    @Test
    fun `a local company that asks for payment to a foreign account is danger`() {
        val v = verdict("ΔΕΗ: Ο λογαριασμός σας είναι ληξιπρόθεσμος. Εξοφλήστε 87,40€ στο $lt.", "+306912345678")
        assertEquals(RiskLevel.DANGER, v.level)
        assertTrue(ReasonCode.TEXT_IBAN_FOREIGN_FOR_COMPANY in v.reasons)
        // The same company named in the sender name.
        val bySender = verdict("Ο λογαριασμός σας είναι ληξιπρόθεσμος. Πληρωμή στο $lt", "ΔΕΗ")
        assertEquals(RiskLevel.DANGER, bySender.level)
    }

    @Test
    fun `a friend sending a foreign account is safe`() {
        assertEquals(RiskLevel.SAFE, verdict("Στείλε μου τα 20€ για το δώρο στο $lt, ευχαριστώ!", "Μαρία").level)
        assertEquals(RiskLevel.SAFE, verdict("My Revolut: $lt", "Nikos").level)
    }

    @Test
    fun `a foreign account with pressure is caution and says do not pay`() {
        val v = verdict("Πληρώστε άμεσα το υπόλοιπο 340€ στο $lt.", "+306912345678")
        assertEquals(RiskLevel.CAUTION, v.level)
        assertTrue(ReasonCode.TEXT_IBAN_FOREIGN in v.reasons)
        assertEquals(UserAction.DO_NOT_PAY, v.action)
    }

    @Test
    fun `a local account is no sign, and without a home country nothing changes`() {
        val local = verdict("ΔΕΗ: εξοφλήστε τον λογαριασμό σας στο $gr.", "ΔΕΗ")
        val ibanReasons = setOf(ReasonCode.TEXT_IBAN_FOREIGN, ReasonCode.TEXT_IBAN_FOREIGN_FOR_COMPANY)
        assertFalse(local.reasons.any { it in ibanReasons })
        val noHome =
            runBlocking {
                MessageCheck(
                    LinkChecker({ LinkContext(brands = brands) }),
                    TextRules(emptyList()),
                    SenderCheck(brands),
                ).check("Πληρώστε άμεσα στο $lt", null).verdict
            }
        assertFalse(ReasonCode.TEXT_IBAN_FOREIGN in noHome.reasons)
    }
}
