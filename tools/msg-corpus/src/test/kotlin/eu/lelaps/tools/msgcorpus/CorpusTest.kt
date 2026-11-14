package eu.lelaps.tools.msgcorpus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CorpusTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun item(
        text: String,
        synthetic: Boolean = false,
        split: Split? = null,
    ) = Item(text, Label.NORMAL, "en", Channel.SMS, "test", synthetic = synthetic, split = split)

    @Test
    fun `csv reads quoted commas, doubled quotes and line breaks inside quotes`() {
        val rows = Csv.parse("A,B\nham,\"Hi, \"\"you\"\"\nthere\"\r\nsmishing,plain\n")
        assertEquals(listOf(listOf("A", "B"), listOf("ham", "Hi, \"you\"\nthere"), listOf("smishing", "plain")), rows)
    }

    @Test
    fun `Mishra and Soni - smishing is scam, ham is normal, advertising spam is dropped`() {
        val items =
            PublicSets.parseMishraSoni(
                "LABEL,TEXT,URL,EMAIL,PHONE\nSmishing,Pay now,Yes,No,No\nham,See you,No,No,No\nspam,Big sale,No,No,No\n",
            )
        assertEquals(listOf(Label.SCAM, Label.NORMAL), items.map { it.label })
    }

    @Test
    fun `UCI - only ham is used`() {
        val items = PublicSets.parseUci("ham\tOk lar\nspam\tWin a prize\n")
        assertEquals(listOf("Ok lar"), items.map { it.text })
    }

    @Test
    fun `duplicates ignore numbers, accents, case and punctuation`() {
        assertEquals(Corpus.dedupeKey("Ο κωδικός σας: 1234."), Corpus.dedupeKey("ο κωδικος σας 98765"))
    }

    @Test
    fun `real items win over synthetic copies`() {
        val kept = Corpus.distinct(listOf(item("Code 1", synthetic = true), item("code 2")))
        assertEquals(listOf(false), kept.map { it.synthetic })
    }

    @Test
    fun `split is stable, synthetic is train only, a fixed split is kept`() {
        val a = item("Meeting moved to 5pm, see you there")
        assertEquals(Corpus.splitOf(a), Corpus.splitOf(a.copy(text = "meeting moved to 6pm see you there")))
        assertEquals(Split.TRAIN, Corpus.splitOf(item("x", synthetic = true)))
        assertEquals(Split.TEST, Corpus.splitOf(item("x", split = Split.TEST)))
    }

    @Test
    fun `split shares are close to 70 15 15`() {
        // Letters only: numbers are ignored by the duplicate key.
        val items =
            (1..3000).map { n ->
                item(
                    "message " + n.toString(26).map { 'a' + it.digitToInt(26) }.joinToString(""),
                )
            }
        val counts = items.groupingBy { Corpus.splitOf(it) }.eachCount()
        assertTrue(counts.toString(), counts.getValue(Split.TRAIN) in 1950..2250)
        assertTrue(counts.toString(), counts.getValue(Split.TEST) in 300..600)
    }

    @Test
    fun `our written items go half to train and half to test, never to validation`() {
        val items =
            (1..400).map { n ->
                item(
                    "μήνυμα " +
                        n.toString(26).map {
                            'α' + it.digitToInt(26) % 24
                        }.joinToString(""),
                ).copy(source = "lelaps-written")
            }
        val counts = items.groupingBy { Corpus.splitOf(it) }.eachCount()
        assertEquals(null, counts[Split.VALIDATION])
        assertTrue(counts.toString(), counts.getValue(Split.TEST) in 120..280)
    }

    @Test
    fun `jsonl round trip`() {
        val f = tmp.newFile("c.jsonl")
        val items =
            listOf(item("Γεια"), item("x", split = Split.TEST).copy(sender = "ELTA", ref = "https://example.org"))
        Corpus.write(f, items)
        assertEquals(items, Corpus.read(f))
    }
}
