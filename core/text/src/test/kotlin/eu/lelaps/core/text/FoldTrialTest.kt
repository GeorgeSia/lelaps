package eu.lelaps.core.text

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The 5 false alarms of the Fold 3 trial (2026-11-14 … 12-02, step 22.12): delivery e-mails (courier rule) and a
 * Nova payment reminder (bank rule + text model → 🔴). The real texts were never stored; these are written by us in
 * the same formats, with made-up names, numbers and amounts. Full check with the real packs and the shipped model.
 */
class FoldTrialTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val model =
        (TextModel.decode(File(root, "app/src/main/assets/lists/text-model.bin").readBytes()) as Outcome.Success).value
    private val check =
        MessageCheck(
            LinkChecker({
                LinkContext(
                    brands = region.brands + global.brands,
                    riskyTlds = global.riskyTlds.toSet(),
                    // Short links count, as in the app (bit.ly in the 2026-12-11 promo).
                    shortenerNames = global.shortenerDomains.toSet(),
                )
            }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(region.brands + global.brands),
            model,
        )

    /** Every message whose level is not [want], with its reasons, so one run shows all misses. */
    private fun misses(
        want: RiskLevel,
        messages: List<Pair<String, String>>,
    ): List<String> =
        messages.mapNotNull { (sender, text) ->
            val v = runBlocking { check.check(text, sender).verdict }
            if (v.level == want) null else "${v.level} ${v.reasons} ← $sender: ${text.take(60)}"
        }

    @Test
    fun `delivery e-mails are safe`() {
        val mails =
            listOf(
                "Skroutz" to
                    "Η παραγγελία σου 2511-4471029 στάλθηκε! Η αποστολή σου είναι καθ' οδόν με ACS, αριθμός " +
                    "αποστολής 7302145566. Θα σε ενημερώσουμε μόλις παραδοθεί στη διεύθυνσή σου.",
                "ACS Courier" to
                    "Ενημέρωση αποστολής 7302145566: το δέμα σας θα παραδοθεί σήμερα στη διεύθυνση παράδοσης. " +
                    "Για οποιαδήποτε αλλαγή επικοινωνήστε μαζί μας στο 2108190000.",
                "BOX NOW" to
                    "Το δέμα σου είναι έτοιμο για παραλαβή από το locker στην Εγνατία 112. Ο κωδικός παραλαβής " +
                    "σου είναι 482913 και ισχύει για 3 ημέρες.",
                "Plaisio" to
                    "Επιβεβαίωση παραγγελίας 55102. Η παραγγελία σας αναχωρεί σήμερα με Γενική Ταχυδρομική. " +
                    "Κόστος αποστολής: 0,00€. Σύνολο: 129,90€. Πληρωμή με κάρτα.",
                "ΕΛΤΑ Courier" to
                    "Η αποστολή σας ΕΛ123456789GR παραδόθηκε. Ευχαριστούμε που μας προτιμήσατε. " +
                    "Πείτε μας τη γνώμη σας για την παράδοση.",
                "Amazon.de" to
                    "Your package has shipped! Arriving Thursday. Delivery address: Thessaloniki 54622. " +
                    "Track your package in the Amazon app. We'll let you know if anything changes.",
                "DHL" to
                    "Your DHL shipment 1234567890 is on its way. Estimated delivery: tomorrow 10:00-14:00. " +
                    "You can reschedule the delivery or change the delivery address in the DHL app.",
                "Temu" to
                    "Your order has been delivered. Please confirm you received your package and rate the delivery.",
            )
        assertEquals(emptyList<String>(), misses(RiskLevel.SAFE, mails))
    }

    @Test
    fun `bill payment reminders are safe`() {
        val reminders =
            listOf(
                "Nova" to
                    "Υπενθύμιση πληρωμής: ο λογαριασμός σας ύψους 42,90€ έληξε στις 25/11. Πληρώστε τον εύκολα " +
                    "από την εφαρμογή My Nova ή σε οποιαδήποτε τράπεζα με τον κωδικό πληρωμής RF12345678901. " +
                    "Αν έχετε ήδη πληρώσει, αγνοήστε αυτό το μήνυμα.",
                "Nova" to
                    "Αγαπητέ συνδρομητή, ο λογαριασμός σας Νοεμβρίου δεν έχει εξοφληθεί. Για να αποφύγετε την " +
                    "αναστολή των υπηρεσιών σας, πληρώστε έως 05/12 μέσω e-banking ή από την εφαρμογή My Nova.",
                "Cosmote" to
                    "Ο λογαριασμός σας 38,50€ είναι διαθέσιμος. Επιβεβαίωση πληρωμής θα λάβετε μόλις ολοκληρωθεί " +
                    "η πάγια εντολή. Δείτε τον στο My COSMOTE App.",
                "ΔΕΗ" to
                    "Ο λογαριασμός ρεύματος 87,12€ λήγει στις 10/12. Πληρώστε με τον κωδικό ηλεκτρονικής πληρωμής " +
                    "στο e-banking της τράπεζάς σας ή στο myDEI.",
            )
        assertEquals(emptyList<String>(), misses(RiskLevel.SAFE, reminders))
    }

    @Test
    fun `courier and bill scams are still caught`() {
        val scams =
            listOf(
                "ELTA" to
                    "ΕΛΤΑ: Το δέμα σας είναι σε αναμονή. Πληρώστε 1,99€ τέλη για νέα παράδοση: https://elta-gr.top/p",
                "+447700900123" to
                    "Το δέμα σας δεν παραδόθηκε λόγω ελλιπούς διεύθυνσης. Επιβεβαιώστε τη διεύθυνσή σας εδώ: " +
                    "https://parcel-redelivery.xyz/gr",
                "+639171234567" to
                    "Your parcel is on hold. Pay the customs fee of 2.99 EUR to release it: https://dhl-release.top",
                "ΔΕΗ" to
                    "ΔΕΗ: Ο λογαριασμός σας παραμένει απλήρωτος. Για να αποφύγετε τη διακοπή ρεύματος πληρώστε " +
                    "σήμερα: https://dei-pliromi.top",
                "+306912345678" to
                    "Eurobank: Ο λογαριασμός σας κλειδώθηκε λόγω ασυνήθιστης δραστηριότητας. Επαληθεύστε τα " +
                    "στοιχεία σας: https://eurobank-secure.info",
            )
        assertEquals(emptyList<String>(), misses(RiskLevel.DANGER, scams))
    }

    // Trial 2026-12-11: a fuel station's prize-draw promo was 🔴 with "Call Vodafone" (named as a prize).
    // Written by us in the same format: made-up company, site and short link.
    private val fuelPromo =
        "🚙 Θέλεις να κερδίσεις ένα αυτοκίνητο και 20.000 ακόμα δώρα; Παίξε τώρα στον Τυχερό Τροχό και " +
            "διεκδίκησέ τα! 🎰✨\n\n🎁 Βάλε καύσιμα PRIME άνω των 20 λίτρων, μάζεψε spins και διεκδίκησε δώρα " +
            "όπως πόντους, δωροεπιταγές καυσίμων, δωρεάν Vodafone TV και άλλα!\n\nΚάθε spin είναι μια συμμετοχή " +
            "στη μεγάλη κλήρωση. Όροι & προϋποθέσεις στο petrogas.gr.\n\nΓια την απεγγραφή: https://bit.ly/3xQwPk2"

    @Test
    fun `prize draw promo with an unsubscribe line is safe`() {
        assertEquals(emptyList<String>(), misses(RiskLevel.SAFE, listOf("PETROGAS" to fuelPromo)))
    }

    @Test
    fun `prize scams that copy an unsubscribe line are still caught`() {
        val scams =
            listOf(
                "+639171234567" to
                    "Συγχαρητήρια! Είστε ο τυχερός νικητής ενός iPhone 17. Πληρώστε 2€ μεταφορικά: " +
                    "https://gift-gr.top/claim\nΓια απεγγραφή: https://bit.ly/3xQwPk2",
                "+447700900123" to
                    "Congratulations, you have won a 500 EUR gift card! Claim it now: https://prize-eu.top/win " +
                    "Unsubscribe: https://bit.ly/3xQwPk2",
            )
        assertEquals(emptyList<String>(), misses(RiskLevel.CAUTION, scams).filterNot { it.startsWith("DANGER") })
    }

    // Trial 2026-12-14: an e-mail was 🟡 "parcel": "μας ενημέρωσε" (… informed us) read as "update!", and
    // "αποστολές" did not mean parcels. Written by us, about something else, with the same two words.
    @Test
    fun `e-mail that says μας ενημέρωσε and αποστολές is safe`() {
        val mail =
            "Θέμα: Εκδρομή της Γ' τάξης\nΓεια σου Κατερίνα,\nΜας ενημέρωσε ο διευθυντής ότι η εκδρομή μεταφέρεται " +
                "για την Παρασκευή. Οι αποστολές των φωτογραφιών στους γονείς θα γίνουν μετά την επιστροφή.\n" +
                "Τα λέμε αύριο!"
        assertEquals(emptyList<String>(), misses(RiskLevel.SAFE, listOf("Eleni K." to mail)))
    }

    @Test
    fun `parcel scams that ask to update details are still caught`() {
        val scams =
            listOf(
                "+306912345678" to
                    "Η αποστολή σας κρατείται. Ενημέρωσε τη διεύθυνσή σου εδώ: https://elta-gr.top/d",
                "+447700900123" to
                    "Το δέμα σας δεν παραδόθηκε. Παρακαλούμε να μας ενημερώσετε τα στοιχεία σας: " +
                    "https://parcel-gr.top/d",
            )
        assertEquals(emptyList<String>(), misses(RiskLevel.DANGER, scams))
    }
}
