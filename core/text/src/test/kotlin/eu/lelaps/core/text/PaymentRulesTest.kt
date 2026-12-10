package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.PackCodec
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Phase 23.2: requests to pay with gift cards, Paysafecard, crypto or money transfer shops. */
class PaymentRulesTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val rules =
        TextRules(
            PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes()).scamPatterns +
                PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes()).scamPatterns,
        )

    private fun verdict(text: String) = MessageVerdict.combine(rules.match(text), emptyList(), null)

    private val scams =
        listOf(
            "Για να παραληφθεί το δέμα σας πληρώστε τα τελωνειακά με κάρτα Paysafecard και στείλτε τον κωδικό.",
            "Αγόρασε 2 κάρτες Google Play των 100€ και στείλε μου φωτογραφία τους, θα σου τα δώσω αύριο.",
            "Καταθέστε τα μετρητά σας στο ATM Bitcoin για να τα προστατέψετε.",
            "Το πρόστιμο εξοφλείται μόνο με δωροκάρτες Apple. Στείλτε μας τους κωδικούς σήμερα.",
            "Μεταφέρετε τις οικονομίες σας σε bitcoin στο πορτοφόλι που σας δίνουμε.",
            "Πληρώστε το τέλος μέσω Western Union σήμερα.",
            "agorase 2 kartes paysafe kai steile mou tous kwdikous",
            "Please buy 3 Google Play gift cards and send me the codes on the back.",
            "Pay the customs fee with Paysafecard to release your parcel.",
            "Send 0.05 BTC to this wallet to unlock your account.",
            "Your funds are at risk. Deposit your cash at a Bitcoin ATM today.",
        )

    private val normal =
        listOf(
            "Πήρα κάρτα Google Play για τον γιο μου.",
            "Το Bitcoin ανέβηκε 5% σήμερα.",
            "Κατεβάστε την εφαρμογή μας από το Google Play.",
            "Αγόρασε δωροκάρτα για τα Χριστούγεννα από τα καταστήματά μας!",
            "Η Paysafecard σας ενεργοποιήθηκε.",
            "Ευχαριστώ πολύ για τη δωροκάρτα!",
            "Thanks for the Amazon gift card!",
            "Your deposit of 0.01 BTC was received.",
            "Gift cards are available in all our stores.",
            "Your Google Play code is 482913. Do not give this code to anyone.",
            "Ο κωδικός για την αγορά σας στο Google Play είναι 482913. Μην τον δώσετε σε κανέναν.",
            "Buy Bitcoin with 0% fees in our app.",
        )

    @Test
    fun `untraceable payment requests are danger with the do-not-pay action`() {
        val wrong =
            scams.filter { t ->
                val v = verdict(t)
                v.level != RiskLevel.DANGER || ReasonCode.TEXT_PATTERN_PAYMENT_METHOD !in v.reasons
            }
        assertEquals("not 🔴: $wrong", emptyList<String>(), wrong)
        scams.forEach { assertEquals(it, UserAction.DO_NOT_PAY, verdict(it).action) }
    }

    @Test
    fun `naming a gift card or crypto without asking to pay with it stays safe`() {
        val wrong = normal.filter { verdict(it).level != RiskLevel.SAFE }
        assertEquals("false alarms: $wrong", emptyList<String>(), wrong)
    }

    @Test
    fun `do not pay wins over the link action`() {
        val link = Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_RISKY_TLD), UserAction.DO_NOT_TAP_LINK)
        val v = MessageVerdict.combine(rules.match(scams[0]), listOf(link), null)
        assertEquals(UserAction.DO_NOT_PAY, v.action)
    }
}
