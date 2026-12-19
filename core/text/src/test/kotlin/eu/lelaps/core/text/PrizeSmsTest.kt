package eu.lelaps.core.text

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

/**
 * User report 2026-12-19 (Fold 3): a "you won the draw" SMS in Greeklish from a Greek mobile number, with a link to a
 * site made 11 days before, passed as 🟢. Written by us in the same format with a made-up number and site.
 * Full check with the real packs and the shipped model, and no new-sites list, so the text alone must catch it.
 */
class PrizeSmsTest {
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
        )

    private fun verdict(
        text: String,
        sender: String? = NUMBER,
    ) = runBlocking { check.check(text, sender).verdict }

    @Test
    fun `reported Greeklish prize SMS is dangerous`() {
        val v =
            verdict(
                "Eisai nikitis! Stin klirosi tis 19-12-2026, i symmetoxi sou me 306900000000 einai nikitria. " +
                    "Deite ta stoixeia: qwzkt.info/Ab12xYz",
            )
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(UserAction.DO_NOT_TAP_LINK, v.action)
    }

    @Test
    fun `same SMS in Greek letters is dangerous`() {
        val v =
            verdict(
                "Είσαι νικητής! Στην κλήρωση της 19-12-2026, η συμμετοχή σου με 306900000000 είναι νικήτρια. " +
                    "Δείτε τα στοιχεία: qwzkt.info/Ab12xYz",
            )
        assertEquals(RiskLevel.DANGER, v.level)
    }

    @Test
    fun `English winner SMS is dangerous`() {
        val v =
            verdict(
                "You are the winner! In the 19-12-2026 draw your entry with 306900000000 won. " +
                    "See the details: qwzkt.info/Ab12xYz",
            )
        assertEquals(RiskLevel.DANGER, v.level)
    }

    @Test
    fun `pasted Greeklish prize SMS is flagged`() {
        val v = verdict("Eisai nikitis! Stin klirosi tis 19-12, deite ta stoixeia: qwzkt.info/Ab12xYz", sender = null)
        assertNotEquals(RiskLevel.SAFE, v.level)
    }

    @Test
    fun `Greeklish parcel scam is flagged`() {
        val v = verdict("To dema sas einai sto teloneio. Pliroste 1,99 eyrw gia tin paradosi edw: qwzkt.top/d")
        assertNotEquals(RiskLevel.SAFE, v.level)
    }

    @Test
    fun `everyday Greeklish from friends is safe`() {
        val messages =
            listOf(
                "Kalispera! Tha eimaste stis 9 sto spiti, fere kai to doro gia ti Maria. Filia",
                "Pame gia kafe avrio? Steile mou otan ftaseis",
                "Kerdisame to stoixima! Eisai nikitis, keraseis esy kafe",
                "Eisai o nikitis tis vradias! Des tis fotografies: photos.app.goo.gl/x1y2z3",
            )
        val misses = messages.filter { verdict(it).level != RiskLevel.SAFE }
        assertEquals(emptyList<String>(), misses)
    }

    @Test
    fun `shop draw with an unsubscribe line is not dangerous`() {
        val v =
            verdict(
                "Συγχαρητήρια! Είσαι ο νικητής της κλήρωσης Δεκεμβρίου. Πέρασε από το κατάστημα για το δώρο σου. " +
                    "Για την απεγγραφή: https://bit.ly/3xQwPk2",
                sender = "MyShop",
            )
        assertNotEquals(RiskLevel.DANGER, v.level)
    }

    private companion object {
        const val NUMBER = "+306912345678"
    }
}
