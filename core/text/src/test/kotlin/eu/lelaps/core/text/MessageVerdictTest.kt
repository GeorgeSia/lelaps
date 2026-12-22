package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import eu.lelaps.core.rules.PatternCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The evidence model of Phase 22: requests, strong / weak signs, signs against. */
class MessageVerdictTest {
    private fun match(
        strong: Int = 0,
        weak: Int = 0,
        asks: Boolean = false,
        neverShare: Boolean = false,
        sensitive: Boolean = false,
        optOut: Boolean = false,
    ) = TextMatch(0, emptySet(), emptyList(), strong, weak, asks || sensitive, neverShare, sensitive, optOut)

    private fun link(vararg reasons: ReasonCode) = Verdict(RiskLevel.CAUTION, reasons.toList())

    private val danger = Verdict(RiskLevel.DANGER, listOf(ReasonCode.LINK_ON_BLOCKLIST))

    private fun level(
        text: TextMatch,
        links: List<Verdict> = emptyList(),
        facts: LinkFacts = LinkFacts(any = links.isNotEmpty()),
        namedSender: Boolean = false,
    ) = MessageVerdict.combine(text, links, null, SenderMatch.NONE, facts, namedSender = namedSender).level

    @Test
    fun `one weak sign never alerts, even with a request`() {
        assertEquals(RiskLevel.SAFE, level(match(weak = 1, asks = true)))
        assertEquals(RiskLevel.SAFE, level(match(), listOf(link(ReasonCode.LINK_SHORTENED))))
    }

    @Test
    fun `two weak signs and a request is caution`() {
        assertEquals(RiskLevel.CAUTION, level(match(weak = 1), listOf(link(ReasonCode.LINK_SHORTENED))))
    }

    @Test
    fun `too many links to check is a strong sign`() {
        // Security check M4: links past the limit are not checked, so they must not pass as safe.
        assertEquals(RiskLevel.CAUTION, level(match(), listOf(link(ReasonCode.LINK_TOO_MANY))))
    }

    @Test
    fun `a strong sign needs a request`() {
        assertEquals(RiskLevel.SAFE, level(match(strong = 1)))
        assertEquals(RiskLevel.CAUTION, level(match(strong = 1, asks = true)))
    }

    @Test
    fun `two strong signs without a request is caution, with a request danger`() {
        assertEquals(RiskLevel.CAUTION, level(match(strong = 2)))
        assertEquals(RiskLevel.DANGER, level(match(strong = 1, asks = true), listOf(link(ReasonCode.LINK_NEW_DOMAIN))))
    }

    @Test
    fun `text model - likely needs another sign, sure alone needs a sensitive request or a link`() {
        fun lvl(
            text: TextMatch,
            model: ModelSign,
        ) = MessageVerdict.combine(text, emptyList(), null, model = model).level
        assertEquals(RiskLevel.SAFE, lvl(match(asks = true), ModelSign.LIKELY))
        assertEquals(RiskLevel.CAUTION, lvl(match(weak = 1, asks = true), ModelSign.LIKELY))
        assertEquals(RiskLevel.CAUTION, lvl(match(sensitive = true), ModelSign.SURE))
        assertEquals(RiskLevel.SAFE, lvl(match(asks = true), ModelSign.SURE)) // "call me back"
        assertEquals(RiskLevel.SAFE, lvl(match(), ModelSign.SURE))
        // Urgency alone does not back up a likely model score.
        val urgent = TextMatch(1, setOf(PatternCategory.URGENCY), listOf("u"), weak = 1, asksAction = true)
        assertEquals(RiskLevel.SAFE, lvl(urgent, ModelSign.LIKELY))
    }

    @Test
    fun `a dangerous link is proof`() {
        assertEquals(RiskLevel.DANGER, level(match(), listOf(danger)))
        assertEquals(RiskLevel.DANGER, level(match(), listOf(danger), LinkFacts(any = true, official = true)))
    }

    @Test
    fun `an official company site lowers the level`() {
        assertEquals(
            RiskLevel.SAFE,
            level(match(strong = 1, asks = true), listOf(Verdict.SAFE), LinkFacts(any = true, official = true)),
        )
    }

    @Test
    fun `an unsubscribe line from a named sender lowers the level by one, never below a dangerous link`() {
        // Real marketing comes from a registered sender name and must offer a way out (law 3471/2006, ePrivacy).
        assertEquals(
            RiskLevel.CAUTION,
            level(match(strong = 1, weak = 2, asks = true, optOut = true), namedSender = true),
        )
        assertEquals(RiskLevel.SAFE, level(match(weak = 2, asks = true, optOut = true), namedSender = true))
        assertEquals(RiskLevel.DANGER, level(match(asks = true, optOut = true), listOf(danger), namedSender = true))
    }

    @Test
    fun `scams that copy an unsubscribe line get no help from it`() {
        // From a phone number or pasted: "Opt out? Stop 80122300p/wk" (UK premium SMS scam in the test set).
        assertEquals(RiskLevel.CAUTION, level(match(weak = 2, asks = true, optOut = true)))
        // Asks to pay, log in or give a code or card: the line does not count. "Claim" and "click" are every
        // prize draw's words, so they alone do not cancel it.
        val rules = TextRules(emptyList())
        assertEquals(
            false,
            rules.match("Πληρώστε 2€ μεταφορικά: https://x.top Για απεγγραφή: https://bit.ly/x").saysOptOut,
        )
        assertEquals(false, rules.match("Verify your card now. Unsubscribe: https://bit.ly/x").saysOptOut)
        assertEquals(true, rules.match("Διεκδίκησε τα δώρα σου! Για την απεγγραφή: https://bit.ly/x").saysOptOut)
        assertEquals(true, rules.match("Click to claim your points. Unsubscribe here").saysOptOut)
    }

    @Test
    fun `a verb after μας or σας tells what happened, it is not a request`() {
        // "Μας ενημέρωσε ο προπονητής" (… informed us) is spelled like the command "ενημέρωσε" (update!).
        listOf("Μας ενημέρωσε ο προπονητής για την προπόνηση", "Σας επιβεβαίωσε την ώρα", "Τον πλήρωσε χθες").forEach {
            assertEquals(it, false, Requests.asksSensitive(TextNormalizer.normalize(it)))
        }
        listOf(
            "Ενημερώστε τα στοιχεία σας",
            "Ενημέρωσε τη διεύθυνσή σου",
            "Παρακαλούμε να μας ενημερώσετε τα στοιχεία της κάρτας",
            "Πληρώστε 1,99€",
        ).forEach { assertEquals(it, true, Requests.asksSensitive(TextNormalizer.normalize(it))) }
    }

    @Test
    fun `unsubscribe lines are found`() {
        listOf(
            "Για την απεγγραφή: https://bit.ly/x",
            "Για διαγραφή από τη λίστα στείλτε STOP στο 54344",
            "Unsubscribe here",
            "To opt out reply STOP",
            "Απεγγραφή εδώ",
        ).forEach { assertEquals(it, true, Requests.saysOptOut(TextNormalizer.normalize(it))) }
        listOf("Σταμάτα να μου γράφεις", "Η διαγραφή του λογαριασμού σας ολοκληρώθηκε", "Stop the car").forEach {
            assertEquals(it, false, Requests.saysOptOut(TextNormalizer.normalize(it)))
        }
    }

    @Test
    fun `never share this code lowers the level only without links`() {
        assertEquals(RiskLevel.SAFE, level(match(strong = 1, asks = true, neverShare = true)))
        assertEquals(
            RiskLevel.CAUTION,
            level(match(strong = 1, asks = true, neverShare = true), listOf(Verdict.SAFE)),
        )
    }

    // The two user reports of 2026-11-13, through the full check with the real packs.
    private val root =
        generateSequence(File("").absoluteFile) {
            it.parentFile
        }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val check =
        MessageCheck(
            LinkChecker({ LinkContext(brands = region.brands + global.brands, riskyTlds = global.riskyTlds.toSet()) }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(region.brands + global.brands),
        )

    @Test
    fun `user report - website security alert with a plain IP address is safe`() =
        runBlocking {
            val email =
                "[Wordfence Alert] my-site.gr Blocking IP 34.106.191.72\n" +
                    "Wordfence has blocked IP address 34.106.191.72.\nUser IP: 34.106.191.72\n" +
                    "User hostname: 72.191.106.34.bc.googleusercontent.com\n" +
                    "NOTE: You are using the free version of Wordfence. Upgrade today:\n" +
                    " - Real-time IP Blocklist blocks the most malicious IPs from accessing your site\n" +
                    "Click here to upgrade to Wordfence Premium:\nhttps://www.wordfence.com/zz1/wordfence-signup/\n" +
                    "To change your alert options, visit: https://my-site.gr/wp-admin/admin.php?page=Wordfence"
            assertEquals(RiskLevel.SAFE, check.check(email, "Wordfence").verdict.level)
        }

    @Test
    fun `user report - shop newsletter is safe`() =
        runBlocking {
            val email =
                "Οι Black Friday προσφορές σε φωνάζουν! Μόνο 279€ Dyson V8!\n" +
                    "Αν βλέπεις περίεργα το email, πάτησε εδώ.\n" +
                    "Αυτό το μήνυμα εστάλη από την εταιρεία Public Retail A.E. (Αρ. Γ.Ε.ΜΗ. 006419801000). " +
                    "Μπορείτε να διαγραφείτε εδώ."
            assertEquals(RiskLevel.SAFE, check.check(email, "Public").verdict.level)
        }

    @Test
    fun `bank one-time code that says never share it is safe`() =
        runBlocking {
            val sms =
                "Κωδικός επιβεβαίωσης: 771204. Ισχύει για 5 λεπτά. " +
                    "Η Τράπεζα Πειραιώς δεν σας ζητά ποτέ αυτόν τον κωδικό."
            assertEquals(RiskLevel.SAFE, check.check(sms, "Piraeus").verdict.level)
        }

    @Test
    fun `fake courier with a look-alike site is still danger`() =
        runBlocking {
            val sms = "ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,99€ εδώ: https://elta-paradosi.top/gr"
            assertEquals(RiskLevel.DANGER, check.check(sms, "+639171234567").verdict.level)
        }
}
