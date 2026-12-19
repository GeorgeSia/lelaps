package eu.lelaps.core.text

import eu.lelaps.core.rules.PatternCategory
import eu.lelaps.core.rules.ScamPattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Greek written in Latin letters ("Eisai nikitis!", user report 2026-12-19): Greek rules must still read it. */
class GreeklishTest {
    private fun skel(text: String) = Greeklish.skeleton(TextNormalizer.normalize(text))

    @Test
    fun `Greek and its Latin spellings fold to one form`() {
        assertEquals(skel("κλήρωση"), skel("klirosi"))
        assertEquals(skel("κλήρωση"), skel("klhrwsh"))
        assertEquals(skel("συμμετοχή σου"), skel("symmetoxi sou"))
        assertEquals(skel("συμμετοχή σου"), skel("simetoxh soy"))
        assertEquals(skel("κάθε"), skel("ka8e"))
        assertEquals(skel("κάθε"), skel("kathe"))
        assertEquals(skel("ευρώ"), skel("eyrw"))
        assertEquals(skel("χρήματα"), skel("chrimata"))
    }

    @Test
    fun `digits stay digits`() {
        assertEquals("19-12-2026 306988", skel("19-12-2026 306988"))
    }

    @Test
    fun `reported message reads as Greeklish`() {
        assertTrue(Greeklish.looks(TextNormalizer.normalize("Eisai nikitis! Stin klirosi tis 19-12-2026")))
        assertTrue(Greeklish.looks(TextNormalizer.normalize("To dema sas einai sto teloneio, pliroste")))
    }

    @Test
    fun `English and Greek text is not Greeklish`() {
        val english =
            listOf(
                "Your parcel is waiting, pay the fee today",
                "The toy shop had a ton of tin soldiers",
                "Dorothy called about the soy milk order",
                "Pay 5 euro to the account by Monday",
            )
        english.forEach { assertFalse(it, Greeklish.looks(TextNormalizer.normalize(it))) }
        assertFalse(Greeklish.looks(TextNormalizer.normalize("Είσαι νικητής στην κλήρωση")))
    }

    @Test
    fun `regex escapes and groups are kept`() {
        assertEquals("\\p{L}+ soi", Greeklish.pattern("\\p{L}+ σου"))
        assertEquals("(?<!na )pliros(te|e)", Greeklish.pattern("(?<!να )πληρωσ(τε|ε)"))
        assertEquals("(?:ks)?", Greeklish.pattern("ξ?"))
        assertEquals("\\bstop\\b", Greeklish.pattern("\\bstop\\b"))
    }

    @Test
    fun `folded pattern matches folded text`() {
        assertTrue(Regex(Greeklish.pattern("συμμετοχ")).containsMatchIn(skel("i simetoxi sou")))
        assertTrue(Regex(Greeklish.pattern("κληρωσ")).containsMatchIn(skel("stin klhrwsh")))
    }

    @Test
    fun `Greek patterns run on Greeklish text`() {
        val prize = ScamPattern("gr-prize", PatternCategory.PRIZE, "el", any = listOf("κληρωσ"), weight = 1)
        val match = TextRules(listOf(prize)).match("Eisai nikitis! Stin klirosi tis 19-12-2026, deite ta stoixeia")
        assertEquals(setOf(PatternCategory.PRIZE), match.categories)
    }

    @Test
    fun `Greek patterns do not run on English text`() {
        val prize = ScamPattern("gr-prize", PatternCategory.PRIZE, "el", any = listOf("δωρο"), weight = 1)
        assertTrue(TextRules(listOf(prize)).match("Dorothy called about the parcel").categories.isEmpty())
    }

    @Test
    fun `Greek requests count in Greeklish`() {
        val match = TextRules(emptyList()).match("Kalispera sas, plirwse tora ta exoda gia to dema")
        assertTrue(match.asksSensitive)
        assertTrue(match.asksAction)
    }
}
