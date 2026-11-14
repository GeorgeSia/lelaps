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
    ) = TextMatch(0, emptySet(), emptyList(), strong, weak, asks || sensitive, neverShare, sensitive)

    private fun link(vararg reasons: ReasonCode) = Verdict(RiskLevel.CAUTION, reasons.toList())

    private val danger = Verdict(RiskLevel.DANGER, listOf(ReasonCode.LINK_ON_BLOCKLIST))

    private fun level(
        text: TextMatch,
        links: List<Verdict> = emptyList(),
        facts: LinkFacts = LinkFacts(any = links.isNotEmpty()),
    ) = MessageVerdict.combine(text, links, null, SenderMatch.NONE, facts).level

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
