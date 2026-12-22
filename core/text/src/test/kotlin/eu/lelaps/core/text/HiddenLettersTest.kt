package eu.lelaps.core.text

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Security check 2026-12-22 (H2): one invisible character or one look-alike letter inside a key word turned a
 * DANGER message into SAFE. The user sees the same text, so the check must see the same text too.
 */
class HiddenLettersTest {
    private val zw = "\u200B"

    @Test
    fun `invisible characters inside words are removed`() {
        assertEquals("gift card bitcoin", TextNormalizer.normalize("gi${zw}ft ca\u00ADrd bit\u2060coin"))
        assertEquals("pay now", TextNormalizer.normalize("p\uFEFFa\u3164y n\u200Do\u200Cw"))
    }

    @Test
    fun `full-width, styled and circled letters become plain letters`() {
        assertEquals(
            "pay gift card",
            // Full-width "pay", mathematical bold "gift", circled "card".
            TextNormalizer.normalize("ｐａｙ " + "\uD835\uDC20\uD835\uDC22\uD835\uDC1F\uD835\uDC2D" + " ⓒⓐⓡⓓ"),
        )
    }

    @Test
    fun `look-alike letters take the alphabet of their word`() {
        // Cyrillic "і" in English words, Latin "o" in Greek words, Latin "a" in a Bulgarian word.
        assertEquals("gift bitcoin", TextNormalizer.normalize("g\u0456ft b\u0456tco\u0456n"))
        assertEquals("το προστιμο", TextNormalizer.normalize("τo πρόστιμo"))
        assertEquals("банка", TextNormalizer.normalize("бaнкa"))
    }

    @Test
    fun `real words of one alphabet stay as they are`() {
        assertEquals("καλημερα hello привет", TextNormalizer.normalize("Καλημέρα hello привет"))
    }

    @Test
    fun `punctuation stays and every kind of space is one space`() {
        assertEquals("wait… now", TextNormalizer.normalize("wait…\u00A0\u2028now"))
    }

    @Test
    fun `hidden or look-alike letters inside words are a sign`() {
        assertTrue(TextNormalizer.hidesLetters("gi${zw}ft card"))
        assertTrue(TextNormalizer.hidesLetters("g\u0456ft card"))
        assertTrue(TextNormalizer.hidesLetters("τo πρόστιμo"))
        assertFalse(TextNormalizer.hidesLetters("Family \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 photo"))
        assertFalse(TextNormalizer.hidesLetters("Καλημέρα hello привет ｐａｙ"))
    }

    @Test
    fun `a first letter typed in the other keyboard layout is not a sign`() {
        // A real shop newsletter has "Eάν" with a Latin E: people switch keyboard layout one letter late.
        assertFalse(TextNormalizer.hidesLetters("\u0045άν επιθυμείτε να μην λαμβάνετε ενημερώσεις, πατήστε \u0065δώ"))
        assertFalse(TextNormalizer.hidesLetters("\u03A4he offer ends today")) // Greek capital T
        // A look-alike letter after the first one is still a trick, also next to a slip.
        assertTrue(TextNormalizer.hidesLetters("P\u03B1y the fee")) // Greek alpha
        assertTrue(TextNormalizer.hidesLetters("\u0045άν πληρώσετε τ\u006F πρόστιμ\u006F")) // Latin o
    }

    @Test
    fun `hidden letters are a strong sign next to a request`() {
        val asks = TextMatch(0, emptySet(), emptyList(), asksAction = true, hidden = true)
        val v = MessageVerdict.combine(asks, emptyList(), null)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertTrue(ReasonCode.TEXT_HIDDEN_LETTERS in v.reasons)
        val alone = TextMatch(0, emptySet(), emptyList(), hidden = true)
        assertEquals(RiskLevel.SAFE, MessageVerdict.combine(alone, emptyList(), null).level)
    }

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
                    shortenerNames = global.shortenerDomains.toSet(),
                )
            }),
            TextRules(region.scamPatterns + global.scamPatterns),
            SenderCheck(region.brands + global.brands),
            model,
            homeCountry = "GR",
        )

    private fun level(text: String) = runBlocking { check.check(text, "+306912345678").verdict.level }

    @Test
    fun `scam texts with hidden or look-alike letters stay dangerous`() {
        val texts =
            listOf(
                "Please pay the fee with gi${zw}ft ca${zw}rd or bit${zw}coin today",
                "Please pay the fee with gi\u00ADft ca\u00ADrd or bit\u00ADcoin today",
                "Please pay the fee with g\u0456ft card or b\u0456tco\u0456n today",
                "Please ｐａｙ the fee with ｇｉｆｔ ｃａｒｄ or ｂｉｔｃｏｉｎ today",
                "Πληρ${zw}ώστε το πρόστ${zw}ιμο με κάρ${zw}τα pay${zw}safe σήμερα " +
                    "αλλιώς θα κλεί${zw}σει ο λογαριασμός σας",
                "Hi m${zw}um, I lost my ph${zw}one, this is my n${zw}ew number. " +
                    "Can you se${zw}nd me mo${zw}ney today? It's ur${zw}gent",
            )
        texts.forEach { assertEquals(it, RiskLevel.DANGER, level(it)) }
    }
}
