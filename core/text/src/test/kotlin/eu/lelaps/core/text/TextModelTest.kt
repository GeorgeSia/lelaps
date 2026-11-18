package eu.lelaps.core.text

import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextModelTest {
    private val spec = FeatureSpec(bits = 12, minGram = 3, maxGram = 5)

    @Test
    fun `numbers, links, accents and case do not change the letter groups`() {
        assertArrayEquals(
            TextFeatures.buckets("Πληρώστε 1,99€ στο https://a-b.top/x", spec),
            TextFeatures.buckets("ΠΛΗΡΩΣΤΕ 7,45€ στο http://other.example/yz", spec),
        )
    }

    @Test
    fun `buckets are sorted, unique and inside the table`() {
        val b = TextFeatures.buckets("aaaa aaaa bbbb", spec)
        assertTrue(b.toList() == b.toList().sorted().distinct())
        assertTrue(b.all { it in 0 until (1 shl spec.bits) })
    }

    @Test
    fun `score is a probability, weights push it up or down`() {
        val text = "pay the fee now"
        val weights = FloatArray(1 shl spec.bits)
        val up =
            TextModel(
                1,
                spec,
                bias = 0f,
                limit = 0.5f,
                weights =
                    weights.copyOf().also { w ->
                        TextFeatures.buckets(text, spec).forEach {
                            w[it] =
                                0.1f
                        }
                    },
            )
        val flat = TextModel(1, spec, bias = 0f, limit = 0.5f, weights = weights)
        assertEquals(0.5f, flat.score(text), 1e-6f)
        assertTrue(up.score(text) > 0.5f)
        assertEquals(ModelSign.LIKELY, up.withLimits(0.5f, 0.99f).signOf(text))
        assertEquals(ModelSign.SURE, up.withLimits(0.5f, 0.55f).signOf(text))
        assertEquals(ModelSign.NONE, flat.withLimits(0.6f, 0.9f).signOf(text))
    }

    @Test
    fun `file round trip keeps everything`() {
        val w = FloatArray(1 shl spec.bits) { (it % 7 - 3) / 10f }
        val m = TextModel(2026111401, spec, bias = -1.25f, limit = 0.7f, weights = w, sure = 0.9f)
        val back = (TextModel.decode(m.encode()) as Outcome.Success).value
        assertEquals(m.version, back.version)
        assertEquals(m.spec, back.spec)
        assertEquals(m.limit, back.limit, 0f)
        assertEquals(m.sure, back.sure, 0f)
        assertEquals(m.score("Πληρώστε σήμερα"), back.score("Πληρώστε σήμερα"), 1e-3f)
    }

    @Test
    fun `the newest model wins, missing ones are skipped`() {
        val old = TextModel(2026111400, spec, 0f, 0.5f, FloatArray(1 shl spec.bits))
        val new = TextModel(2026120100, spec, 0f, 0.5f, FloatArray(1 shl spec.bits))
        assertEquals(new, TextModel.newest(old, new))
        assertEquals(new, TextModel.newest(null, new))
        assertEquals(null, TextModel.newest(null, null))
    }

    @Test
    fun `broken files are refused`() {
        assertTrue(TextModel.decode(ByteArray(10)) is Outcome.Failure)
        val good = TextModel(1, spec, 0f, 0.5f, FloatArray(1 shl spec.bits)).encode()
        assertTrue(TextModel.decode(good.copyOf(good.size - 4)) is Outcome.Failure)
    }

    @Test
    fun `scoring a long message is fast`() {
        val m = TextModel(1, FeatureSpec(18, 3, 5), 0f, 0.5f, FloatArray(1 shl 18))
        val text = "ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,99€ εδώ: https://elta-paradosi.top/gr ".repeat(6)
        repeat(200) { m.score(text) } // warm up
        // Best of 5 rounds: another busy program (emulator, CI neighbour) must not fail the test.
        val perMessageMs =
            (1..5).minOf {
                val start = System.nanoTime()
                repeat(1000) { m.score(text) }
                (System.nanoTime() - start) / 1e6 / 1000
            }
        assertTrue("$perMessageMs ms", perMessageMs < 1.0)
    }
}
