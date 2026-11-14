package eu.lelaps.tools.msgcorpus

import java.text.Normalizer
import kotlin.random.Random

/**
 * Generated training variants of our written Greek items (22.5): Greeklish, other
 * amounts, other company names and other made-up links. Only from train items: a variant of a test item would
 * leak the test into training. Always `synthetic` (train only). Same input → same output.
 */
object Augment {
    private const val RANDOM_VARIANTS = 6

    private val groups =
        listOf(
            listOf("ΕΛΤΑ", "ACS", "Speedex", "BOX NOW", "Γενική Ταχυδρομική", "Skroutz Last Mile", "Courier Center"),
            listOf("Eurobank", "Πειραιώς", "Alpha Bank", "Εθνική Τράπεζα", "Τράπεζα Κύπρου", "Viva Wallet"),
            listOf("ΑΑΔΕ", "gov.gr", "e-ΕΦΚΑ", "ΕΟΠΥΥ", "myAADE"),
            listOf("ΔΕΗ", "ΕΥΔΑΠ", "Protergia", "Ήρων", "ΕΥΑΘ"),
            listOf("COSMOTE", "Vodafone", "Nova", "Netflix", "Spotify"),
        )
    private val fakeHosts =
        listOf("pay-gr.top", "gr-secure.xyz", "info-gr.online", "paradosi-gr.com", "epistrofi.site", "gr-pay.info")
    private val madeUpLink =
        Regex("https?://[^\\s]+|\\b[a-z0-9-]+\\.(top|xyz|online|info|site|net|com|help)(/[^\\s]*)?")

    /** "1,99€", "10.000€", "250 €". */
    private val amount = Regex("\\d+([.,]\\d+)*\\s?€")

    fun of(seeds: List<Item>): List<Item> =
        seeds
            .filter { it.source.startsWith(Corpus.WRITTEN) && it.lang != "en" && Corpus.splitOf(it) == Split.TRAIN }
            .flatMap(::variants)

    fun refOf(text: String) = "variant-of:" + Integer.toHexString(Corpus.dedupeKey(text).hashCode())

    private fun variants(item: Item): List<Item> {
        val random = Random(Corpus.dedupeKey(item.text).hashCode())
        val swapped = (1..RANDOM_VARIANTS).map { swapAll(item.text, item.label, random) }
        val texts = swapped + (listOf(item.text) + swapped).map(::greeklish)
        return texts.distinct().filter { it != item.text }.map { text ->
            item.copy(
                text = text,
                lang = if (text.any(::isGreek)) "el" else "greeklish",
                source = "lelaps-generated",
                synthetic = true,
                split = null,
                ref = refOf(item.text),
            )
        }
    }

    private fun isGreek(c: Char) = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.GREEK

    private fun swapAll(
        text: String,
        label: Label,
        random: Random,
    ): String {
        var t = amount.replace(text) { "${random.nextInt(1, 99)},${random.nextInt(10, 99)}€" }
        // Company names and links change only in scams: a normal bill must keep its company and its real site.
        if (label == Label.SCAM) {
            groups.forEach { group ->
                group.firstOrNull { t.contains(it) }?.let { found -> t = t.replace(found, group.random(random)) }
            }
            t = madeUpLink.replace(t) { "https://${fakeHosts.random(random)}/${random.nextInt(100, 999)}" }
        }
        return t
    }

    private val digraphs = listOf("ου" to "ou", "ΟΥ" to "OU", "Ου" to "Ou")
    private val letters =
        mapOf(
            'α' to "a",
            'β' to "v",
            'γ' to "g",
            'δ' to "d",
            'ε' to "e",
            'ζ' to "z",
            'η' to "i",
            'θ' to "th",
            'ι' to "i",
            'κ' to "k",
            'λ' to "l",
            'μ' to "m",
            'ν' to "n",
            'ξ' to "ks",
            'ο' to "o",
            'π' to "p",
            'ρ' to "r",
            'σ' to "s",
            'ς' to "s",
            'τ' to "t",
            'υ' to "y",
            'φ' to "f",
            'χ' to "x",
            'ψ' to "ps",
            'ω' to "o",
            ';' to "?",
        )

    /** Greek to Greeklish, the way people type it: "Πληρώστε" → "Pliroste", "κωδικός" → "kodikos". */
    fun greeklish(text: String): String {
        var t = stripAccents(text)
        digraphs.forEach { (gr, lat) -> t = t.replace(gr, lat) }
        return buildString {
            t.forEach { c ->
                val lower = c.lowercaseChar()
                val mapped = letters[lower]
                when {
                    mapped == null -> append(c)
                    c.isUpperCase() -> append(mapped.replaceFirstChar { it.uppercaseChar() })
                    else -> append(mapped)
                }
            }
        }
    }

    private fun stripAccents(text: String) =
        Normalizer.normalize(
            text,
            Normalizer.Form.NFD,
        ).replace(Regex("\\p{Mn}+"), "")
}
