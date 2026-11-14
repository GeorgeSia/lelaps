package eu.lelaps.tools.msgcorpus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AugmentTest {
    private fun written(
        text: String,
        label: Label = Label.SCAM,
    ) = Item(text, label, "el", Channel.SMS, "lelaps-written-from-report")

    // Words, not numbers, must differ: numbers are ignored by the split key.
    private fun word(n: Int) = n.toString(20).map { 'α' + it.digitToInt(20) }.joinToString("")

    private val seeds =
        (1..40).map { written("ΕΛΤΑ: Το δέμα σας ${word(it)} κρατείται. Πληρώστε 1,99€ στο https://elta-a.top") } +
            (1..40).map { written("Καλημέρα, θα έρθω ${word(it)} το απόγευμα για τον καφέ", Label.NORMAL) }

    @Test
    fun `greeklish keeps the words readable`() {
        assertEquals("pliroste to dema sas", Augment.greeklish("πληρώστε το δέμα σας"))
        assertEquals("Kalimera, pou eisai?", Augment.greeklish("Καλημέρα, πού είσαι;"))
        assertEquals("ELTA: kodikos", Augment.greeklish("ΕΛΤΑ: κωδικός"))
    }

    @Test
    fun `variants are synthetic, keep the label and come only from train items`() {
        val out = Augment.of(seeds)
        assertTrue(out.isNotEmpty())
        assertTrue(out.all { it.synthetic })
        val trainTexts = seeds.filter { Corpus.splitOf(it) == Split.TRAIN }.map { it.text }.toSet()
        val testTexts = seeds.filter { Corpus.splitOf(it) == Split.TEST }.map { it.text }.toSet()
        assertTrue(testTexts.isNotEmpty())
        assertTrue(out.all { it.ref in trainTexts.map { t -> Augment.refOf(t) } })
        assertTrue(out.none { it.ref in testTexts.map { t -> Augment.refOf(t) } })
        assertEquals(out.filter { it.label == Label.SCAM }.size > 0, true)
    }

    @Test
    fun `same input gives the same variants`() {
        assertEquals(Augment.of(seeds), Augment.of(seeds))
    }
}
