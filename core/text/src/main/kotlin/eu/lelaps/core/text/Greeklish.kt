package eu.lelaps.core.text

/**
 * Greek written in Latin letters ("Eisai nikitis! Stin klirosi…"). Scammers use it because Greek-only rules miss it
 * (user report 2026-12-19). Spelling varies a lot (η = i / h, ω = o / w, υ = y / u / i, θ = th / 8), so Greek text,
 * Greeklish text and Greek patterns are all folded to one Latin form ([skeleton], [pattern]) and compared there.
 * Works on [TextNormalizer.normalize]d text.
 */
object Greeklish {
    private val greek =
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
            'υ' to "i",
            'φ' to "f",
            'χ' to "x",
            'ψ' to "ps",
            'ω' to "o",
        )

    /** Latin letters that stand for one Greek sound in Greeklish: y / u / h → ι-sound, w → ο. */
    private val latin = mapOf('y' to "i", 'u' to "i", 'h' to "i", 'w' to "o", 'c' to "k")

    /** Common Greek words in Greeklish; 2 = never English, 1 = also an English word ("ton", "tin", "soy"). */
    private val markers =
        listOf(
            "kai",
            "einai",
            "eisai",
            "eiste",
            "iste",
            "gia",
            "apo",
            "stin",
            "ston",
            "stis",
            "sto",
            "tha",
            "oti",
            "deite",
            "dite",
            "patiste",
            "parakalo",
            "simera",
            "avrio",
            "tora",
            "edo",
            "mazi",
            "poli",
            "kerdises",
            "kerdisate",
            "sigxaritiria",
            "nikitis",
            "klirosi",
            "logariasmo",
            "kodiko",
            "dema",
            "pliroste",
            "eimaste",
            "kalispera",
            "kalimera",
            "esi",
            "emeis",
            "esis",
            "pame",
        ).associateWith { 2 } +
            listOf("sas", "mas", "soi", "moi", "toi", "tis", "tin", "ton", "na", "me", "se").associateWith { 1 }

    private const val MIN_MARKER_POINTS = 3
    private val word = Regex("[a-z]+")

    /**
     * Latin-only text with enough common Greek words, at least one of them never English ("toy", "ton", "tin" alone
     * are English). Text with Greek letters is Greek, not this.
     */
    fun looks(normalized: String): Boolean {
        if (normalized.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.GREEK }) return false
        val points = word.findAll(skeleton(normalized)).map { it.value }.toSet().mapNotNull { markers[it] }
        return points.sum() >= MIN_MARKER_POINTS && points.any { it >= 2 }
    }

    /** One Latin form for Greek and Greeklish text: "κλήρωση", "klirosi" and "klhrwsh" all become "klirosi". */
    fun skeleton(normalized: String): String {
        val out = StringBuilder(normalized.length)
        var last: Char? = null
        var i = 0
        while (i < normalized.length) {
            val c = normalized[i]
            // "ka8e" = "κάθε": an 8 next to a letter is θ; in "306988" it stays a digit.
            val besideLetter =
                normalized.getOrNull(i - 1)?.isLetter() == true || normalized.getOrNull(i + 1)?.isLetter() == true
            val folded = if (c == '8' && besideLetter) "th" to 1 else fold(c, normalized.getOrNull(i + 1))
            if (folded == null) {
                out.append(c)
                last = null
            } else {
                val (text, used) = folded
                // Double letters fold to one: "συμμετοχή" and "simetoxi" spell the same word.
                out.append(if (last != null && text.first() == last) text.drop(1) else text)
                last = text.last()
                i += used - 1
            }
            i++
        }
        return out.toString()
    }

    /**
     * The same folding for a regex source: letters fold as in [skeleton]; escapes ("\\p{L}", "\\b"), group flags and
     * the rest of the syntax stay. A folded letter that becomes two ("ξ" → "ks") is grouped before a quantifier.
     */
    fun pattern(source: String): String {
        val out = StringBuilder(source.length)
        var last: Char? = null
        var i = 0
        while (i < source.length) {
            val c = source[i]
            when {
                c == '\\' -> {
                    val end = escapeEnd(source, i)
                    out.append(source, i, end)
                    last = null
                    i = end
                }
                c == '(' && source.getOrNull(i + 1) == '?' -> {
                    var end = i + 2
                    while (end < source.length && source[end] in 'a'..'z') end++
                    out.append(source, i, end)
                    last = null
                    i = end
                }
                else -> {
                    val folded = fold(c, source.getOrNull(i + 1))
                    if (folded == null) {
                        out.append(c)
                        last = null
                        i++
                    } else {
                        val (text, used) = folded
                        val quantified = source.getOrNull(i + used)?.let { it in QUANTIFIERS } == true
                        if (quantified) {
                            out.append(if (text.length > 1) "(?:$text)" else text)
                            last = null
                        } else {
                            out.append(if (last != null && text.first() == last) text.drop(1) else text)
                            last = text.last()
                        }
                        i += used
                    }
                }
            }
        }
        return out.toString()
    }

    /** Folded form of one letter (and how many characters it used: "ch", "ph", "th" use two); null if not a letter. */
    private fun fold(
        c: Char,
        next: Char?,
    ): Pair<String, Int>? {
        val lower = c.lowercaseChar()
        greek[lower]?.let { return it to 1 }
        if (lower !in 'a'..'z') return null
        val nextLower = next?.lowercaseChar()
        if (nextLower == 'h') {
            when (lower) {
                'c' -> return "x" to 2
                'p' -> return "f" to 2
                't' -> return "th" to 2
            }
        }
        return (latin[lower] ?: lower.toString()) to 1
    }

    private fun escapeEnd(
        source: String,
        start: Int,
    ): Int {
        val kind = source.getOrNull(start + 1) ?: return start + 1
        val open = source.getOrNull(start + 2)
        val close =
            when {
                (kind == 'p' || kind == 'P') && open == '{' -> '}'
                kind == 'k' && open == '<' -> '>'
                else -> return start + 2
            }
        val end = source.indexOf(close, start + 2)
        return if (end < 0) source.length else end + 1
    }

    private const val QUANTIFIERS = "?*+{"
}
