package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.PackCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SenderCheckTest {
    private val root =
        generateSequence(File("").absoluteFile) {
            it.parentFile
        }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val check = SenderCheck(region.brands + global.brands)
    private val rules = TextRules(region.scamPatterns + global.scamPatterns)

    private fun sign(
        sender: String,
        text: String = "Γεια σας",
    ) = check.check(sender, text).sign

    @Test
    fun `digit in place of a letter copies a brand`() {
        assertEquals(SenderSign.LOOKALIKE, sign("E1TA"))
        assertEquals(SenderSign.LOOKALIKE, sign("Eur0bank"))
        assertEquals(SenderSign.LOOKALIKE, sign("PayPa1"))
        assertEquals("ΕΛΤΑ", check.check("E1TA", "").brand?.name)
    }

    @Test
    fun `Greek and Latin letters mixed in one name copy a brand`() {
        // Greek Ε and Τ with Latin L and A.
        assertEquals(SenderSign.LOOKALIKE, sign("ΕLΤA"))
        // Cyrillic о in Cosmote.
        assertEquals(SenderSign.LOOKALIKE, sign("Cosmоte"))
    }

    @Test
    fun `hidden characters inside a company name copy it`() {
        assertEquals(SenderSign.LOOKALIKE, sign("ΕΛ\u200BΤΑ"))
        assertEquals("ΕΛΤΑ", check.check("ΕΛ\u00ADΤΑ", "").brand?.name)
        assertEquals(null, sign("ΕΛΤΑ"))
    }

    @Test
    fun `whole words in two alphabets are a real company name`() {
        assertEquals(null, sign("ΕΛΤΑ Courier"))
        assertEquals(null, sign("ΕΛΤΑ-Courier"))
        // Mixing inside a word is still a trick.
        assertEquals(SenderSign.LOOKALIKE, sign("ΕLΤA Courier"))
        assertEquals(SenderSign.LOOKALIKE, sign("Ε1ΤΑ Courier"))
    }

    @Test
    fun `one letter off a long brand name copies it`() {
        assertEquals(SenderSign.LOOKALIKE, sign("Eurobamk"))
        assertEquals(SenderSign.LOOKALIKE, sign("Vodafonne"))
        assertEquals(SenderSign.LOOKALIKE, sign("Cosrnote"))
    }

    @Test
    fun `exact brand names and spellings are fine`() {
        listOf(
            "ELTA",
            "ΕΛΤΑ",
            "Ελτα",
            "Eurobank",
            "EUROBANK",
            "Cosmote",
            "COSMOTE",
            "Alpha Bank",
            "AlphaBank",
            "ACS",
            "DHL",
            "BOX NOW",
            "Πειραιώς",
        )
            .forEach { assertNull(it, sign(it)) }
    }

    @Test
    fun `ordinary names and short codes are fine`() {
        listOf(
            "Mum",
            "Μαμά",
            "Γιώργος",
            "Nikos Papadopoulos",
            "54345",
            "Viber",
            "Info",
            "Delta",
            "Alba",
            "Dimitra",
            "Nikos",
            "Anna",
        )
            .forEach { assertNull(it, sign(it)) }
    }

    @Test
    fun `common Greek names and real SMS senders give no false alarm`() {
        val people =
            listOf(
                "Γιώργος",
                "Μαρία",
                "Ελένη",
                "Δημήτρης",
                "Κώστας",
                "Νίκος",
                "Αλέξανδρος",
                "Σοφία",
                "Βασίλης",
                "Χρήστος",
                "Παναγιώτης",
                "Αικατερίνη",
                "Ευάγγελος",
                "Αθηνά",
                "Αλεξάνδρα",
                "Giorgos",
                "Maria",
                "Eleni",
                "Kostas",
                "Alex",
                "Elena",
                "Nina",
                "Dina",
                "Tasos",
                "Vicky",
                "Boss",
                "Δουλειά",
                "Μπαμπάς",
                "Γιαγιά",
                "Σπίτι",
            )
        val senders =
            listOf(
                "WIND",
                "efood",
                "Wolt",
                "Bolt",
                "Uber",
                "e-EFKA",
                "gov.gr",
                "AADE",
                "Skroutz",
                "Public",
                "Kotsovolos",
                "Plaisio",
                "Lidl",
                "Sklavenitis",
                "MyMarket",
                "OTE",
                "Zara",
                "IKEA",
                "Apple",
                "Google",
                "Revolut",
                "Viva",
            )
        (people + senders).forEach { assertNull(it, sign(it)) }
    }

    @Test
    fun `brand named in a message from a personal number`() {
        assertEquals(SenderSign.PERSONAL_NUMBER, sign("+30 694 123 4567", "ΕΛΤΑ: Το δέμα σας περιμένει"))
        assertEquals(SenderSign.PERSONAL_NUMBER, sign("6941234567", "Eurobank: ασυνήθιστη κίνηση"))
        assertEquals(SenderSign.PERSONAL_NUMBER, sign("+44 7700 900123", "Your Amazon order is on hold"))
    }

    @Test
    fun `personal number without a brand, or a short code with one, is fine`() {
        assertNull(sign("+30 694 123 4567", "Θα αργήσω λίγο, έρχομαι"))
        assertNull(sign("54345", "ΕΛΤΑ: Το δέμα σας παραδόθηκε"))
        assertNull(sign("ELTA", "ΕΛΤΑ: Το δέμα σας παραδόθηκε"))
    }

    @Test
    fun `brand word must stand alone in the message`() {
        // "dei" inside "ideia", "ups" inside "groups": not a brand mention.
        assertNull(sign("+30 694 123 4567", "Great ideia for the groups"))
    }

    @Test
    fun `lookalike sender alone is caution, with any other sign danger`() {
        val alone = MessageVerdict.combine(rules.match("Γεια σας"), emptyList(), null, check.check("E1TA", ""))
        assertEquals(RiskLevel.CAUTION, alone.level)
        assertEquals(ReasonCode.SENDER_LOOKALIKE, alone.reasons.first())

        val parcel = "Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€."
        val withText = MessageVerdict.combine(rules.match(parcel), emptyList(), null, check.check("E1TA", parcel))
        assertEquals(RiskLevel.DANGER, withText.level)
        assertEquals(ReasonCode.SENDER_LOOKALIKE, withText.reasons.first())
    }

    @Test
    fun `personal number is a weak sign that needs another sign`() {
        val text = "Πέρασα από τα ΕΛΤΑ, έρχομαι σε λίγο"
        val alone = MessageVerdict.combine(rules.match(text), emptyList(), null, check.check("+306941234567", text))
        assertEquals(RiskLevel.SAFE, alone.level)
        assertTrue(alone.reasons.isEmpty())

        // Two weak signs (personal number + urgency) and a request.
        val urgent = "ΕΛΤΑ: τελευταία ειδοποίηση, καλέστε μας άμεσα"
        val withUrgency =
            MessageVerdict.combine(
                rules.match(urgent),
                emptyList(),
                null,
                check.check("+306941234567", urgent),
            )
        assertTrue(withUrgency.level != RiskLevel.SAFE)
        assertTrue(ReasonCode.SENDER_PERSONAL_NUMBER in withUrgency.reasons)

        val risky = Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_NEW_DOMAIN))
        val withLink =
            MessageVerdict.combine(
                rules.match(text),
                listOf(risky),
                null,
                check.check("+306941234567", text),
            )
        // Phase 26: a site made in the last days, sent by a personal number, is danger by itself.
        assertEquals(RiskLevel.DANGER, withLink.level)
    }

    @Test
    fun `no sender keeps the old result`() {
        val text = "Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€."
        assertEquals(
            MessageVerdict.combine(rules.match(text), emptyList(), null),
            MessageVerdict.combine(rules.match(text), emptyList(), null, SenderMatch.NONE),
        )
    }

    @Test
    fun `a stranger sharing a news article is not a company message`() {
        val text = "Δες τι γράφει η Καθημερινή σήμερα για το Πρωτο Θέμα https://www.kathimerini.gr/x"
        assertNull(check.check("+306941234567", text).sign)
        assertNull(check.claimedBrand(null, text))
        assertNull(check.check("Kathimerlni", "hello").sign)
    }

    @Test
    fun `tells when the sender is a personal number`() {
        assertTrue(check.check("+30 694 123 4567", "hi").personalNumber)
        assertTrue(check.check("6941234567", "ΕΛΤΑ: το δέμα σας").personalNumber)
        assertFalse(check.check("54321", "hi").personalNumber)
        assertFalse(check.check("Maria", "hi").personalNumber)
        assertFalse(check.check("ELTA", "hi").personalNumber)
    }
}
