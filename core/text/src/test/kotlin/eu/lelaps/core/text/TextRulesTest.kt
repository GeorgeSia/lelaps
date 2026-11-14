package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.PackCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TextRulesTest {
    private val root =
        generateSequence(File("").absoluteFile) {
            it.parentFile
        }.first { File(it, "settings.gradle.kts").exists() }
    private val rules =
        TextRules(
            PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes()).scamPatterns +
                PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes()).scamPatterns,
        )

    private fun level(text: String) = MessageVerdict.combine(rules.match(text), emptyList(), null).level

    private val scams =
        listOf(
            "ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€ για την παράδοση.",
            "Το δεμα σας κρατειται στο τελωνείο. Επιβεβαιώστε τη διεύθυνσή σας σήμερα.",
            "Eurobank: Η κάρτα σας μπλοκαρίστηκε λόγω ασυνήθιστης συναλλαγής. Επαληθεύστε τα στοιχεία σας.",
            "Ο λογαριασμός σας έχει ανασταλεί. Επιβεβαιώστε τον κωδικό σας άμεσα.",
            "ΑΑΔΕ: Δικαιούστε επιστροφή φόρου 247,80€. Συμπληρώστε τα στοιχεία σας.",
            "Μαμά, χάλασε το κινητό μου, αυτό είναι το νέο μου νούμερο. Στείλε μου μήνυμα στο WhatsApp.",
            "Γεια σου μανούλα, άλλαξα νούμερο, σώσε αυτό",
            "Speedex: Το δέμα σας είναι σε αναμονή. Ενημερώστε τη διεύθυνση παράδοσης εδώ.",
            "ACS: αποτυχία παράδοσης δέματος, πληρώστε τα έξοδα αποστολής 0,99€",
            "BOX NOW: Το δέμα σας επιστράφηκε. Επιβεβαιώστε τα στοιχεία για νέα παράδοση.",
            "Πειραιώς: Ο λογαριασμός σας κλειδώθηκε. Επιβεβαιώστε τα στοιχεία σας για να τον ξεκλειδώσετε.",
            "Alpha Bank: Ασυνήθιστη συναλλαγή 890€ στην κάρτα σας. Αν δεν την κάνατε, ακυρώστε την.",
            "Εθνική: Η πρόσβαση στο e-banking ανεστάλη. Πατήστε εδώ για επαλήθευση.",
            "Στείλτε μου τον κωδικό που σας ήρθε με SMS για να ακυρώσω τη συναλλαγή.",
            "gov.gr: Έχετε εκκρεμή επιστροφή φόρου. Συμπληρώστε τα στοιχεία της κάρτας σας.",
            "e-ΕΦΚΑ: Δικαιούστε επίδομα 400€. Επιβεβαιώστε τα στοιχεία σας.",
            "ΕΛ.ΑΣ.: Έχετε απλήρωτο πρόστιμο τροχαίας. Πληρώστε σήμερα για να μην αυξηθεί.",
            "Μπαμπά, άλλαξα κινητό, αυτό είναι το νέο μου νούμερο. Μου στέλνεις κάτι επειγόντως;",
            "Γιαγιά, χάλασε το κινητό μου, γράψε μου σε αυτό το νέο νούμερο",
            "Επενδύστε σε κρυπτονομίσματα με εγγυημένη απόδοση 30% τον μήνα.",
            "Your parcel could not be delivered. Pay the customs fee to reschedule.",
            "Your bank account has been suspended due to unusual activity. Verify now.",
            "Hi Mum, my phone broke, this is my new number",
            "HMRC: You are eligible for a tax refund. Claim now.",
        )

    private val normal =
        listOf(
            "Καλημέρα! Θα έρθεις το βράδυ για φαγητό;",
            "Ο κωδικός σας για τη σύνδεση είναι 123456. Μην τον δώσετε σε κανέναν.",
            "Το ραντεβού σας στον οδοντίατρο είναι αύριο στις 10:00.",
            "Μαμά, θα αργήσω λίγο σήμερα.",
            "Η παραγγελία σας από το Skroutz στάλθηκε.",
            "Urgent: please call me back when you can",
            "See you tomorrow at the station",
            "Ο λογαριασμός του νερού είναι 23,40€. Ευχαριστούμε.",
            "Χρόνια πολλά! Να είσαι πάντα καλά!",
            "Your order has shipped and will arrive on Friday.",
            "Η Eurobank σας ενημερώνει: η κάρτα σας εκδόθηκε και θα σταλεί στο κατάστημα.",
            "Ο κωδικός σας είναι 482913. Μην τον δώσετε σε κανέναν, ούτε σε υπάλληλο της τράπεζας.",
            "Το δέμα σας παραδόθηκε στο BOX NOW locker. Κωδικός παραλαβής στην εφαρμογή.",
            "Γεια σου μαμά, φτάσαμε σπίτι, όλα καλά.",
            "Ο λογαριασμός ρεύματος του μήνα είναι 54,20€ και λήγει στις 30/11.",
            "Καλή χρονιά! Ευχαριστούμε που μας προτιμήσατε.",
            "Θα σε πάρω τηλέφωνο αργότερα, είμαι σε σύσκεψη.",
            "Η συνάντηση μεταφέρθηκε για την Πέμπτη στις 18:00.",
        )

    /** Scam-like wording that asks for nothing and has no link: real notices look the same (Phase 22). */
    private val noRequest =
        listOf(
            "ΔΕΗ: Ο λογαριασμός ρεύματος είναι απλήρωτος. Θα γίνει διακοπή ρεύματος αύριο.",
            "ΕΥΔΑΠ: Ο λογαριασμός νερού είναι ληξιπρόθεσμος. Θα γίνει διακοπή υδροδότησης.",
            "Συγχαρητήρια! Κερδίσατε δώρο 500€ από την κλήρωση του σούπερ μάρκετ.",
        )

    @Test
    fun `scam wording without a request is not enough, with a link it is`() {
        val safeAlone = noRequest.filter { level(it) == RiskLevel.SAFE }
        assertEquals(noRequest, safeAlone)
        val risky = Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_RISKY_TLD), UserAction.DO_NOT_TAP_LINK)
        noRequest.forEach {
            assertTrue(it, MessageVerdict.combine(rules.match(it), listOf(risky), null).level != RiskLevel.SAFE)
        }
    }

    @Test
    fun `scam texts are flagged`() {
        val missed = scams.filter { level(it) == RiskLevel.SAFE }
        assertEquals("missed: $missed", emptyList<String>(), missed)
    }

    @Test
    fun `normal texts are safe`() {
        val wrong = normal.filter { level(it) != RiskLevel.SAFE }
        assertEquals("false alarms: $wrong", emptyList<String>(), wrong)
    }

    @Test
    fun `normalizer removes greek accents and final sigma`() {
        assertEquals("δεμα σασ", TextNormalizer.normalize("Δέμα  σας"))
        assertEquals("el", TextNormalizer.language("Το δέμα σας"))
        assertEquals("en", TextNormalizer.language("Your parcel"))
    }

    @Test
    fun `risky link plus pattern is danger`() {
        val v =
            MessageVerdict.combine(
                rules.match("Το δέμα σας: πληρώστε εδώ"),
                listOf(Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_NEW_DOMAIN), UserAction.DO_NOT_TAP_LINK)),
                null,
            )
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(UserAction.DO_NOT_TAP_LINK, v.action)
    }

    @Test
    fun `family scam asks not to reply - caution alone, danger when it asks for something`() {
        val v = MessageVerdict.combine(rules.match("Μαμά χάλασε το κινητό μου, νέο νούμερο"), emptyList(), null)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(UserAction.DO_NOT_REPLY, v.action)
        val asks =
            MessageVerdict.combine(
                rules.match("Μαμά χάλασε το κινητό μου, νέο νούμερο. Στείλε μου 300€"),
                emptyList(),
                null,
            )
        assertEquals(RiskLevel.DANGER, asks.level)
    }

    @Test
    fun `ai is one strong sign - it needs a request`() {
        val ai = AiResult(isScam = true, confidence = 0.9f)
        assertEquals(RiskLevel.SAFE, MessageVerdict.combine(rules.match("hello there"), emptyList(), ai).level)
        val asks = MessageVerdict.combine(rules.match("hello, please reply to me"), emptyList(), ai)
        assertEquals(RiskLevel.CAUTION, asks.level)
        assertTrue(ReasonCode.TEXT_AI_SCAM in asks.reasons)
        // AI never makes 🔴: a strong pattern + AI + request stays 🟡.
        assertEquals(
            RiskLevel.CAUTION,
            MessageVerdict.combine(rules.match("Το δέμα σας: πληρώστε εδώ"), emptyList(), ai).level,
        )
        val lowConfidence = AiResult(isScam = true, confidence = 0.5f)
        assertEquals(
            RiskLevel.SAFE,
            MessageVerdict.combine(rules.match("hello, please reply to me"), emptyList(), lowConfidence).level,
        )
    }
}
