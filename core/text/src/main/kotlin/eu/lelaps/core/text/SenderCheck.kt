package eu.lelaps.core.text

import eu.lelaps.core.link.Lookalike
import eu.lelaps.core.link.RegistrableDomain
import eu.lelaps.core.rules.Brand

/** What the sender name of a message tells (plan F7, v1.3.1). */
enum class SenderSign {
    /** Name copies a known company with a small change: "E1TA", "Eur0bank", Greek and Latin letters mixed. */
    LOOKALIKE,

    /** The text names a known company, but the sender is a personal phone number. */
    PERSONAL_NUMBER,
}

data class SenderMatch(
    val sign: SenderSign?,
    val brand: Brand? = null,
    /** The sender is a personal phone number (8+ digits), so not a saved contact name or a company short code. */
    val personalNumber: Boolean = false,
) {
    companion object {
        val NONE = SenderMatch(null)
    }
}

/**
 * Checks the sender name shown in a message notification (SMS sender name, number or contact name).
 * Pure Kotlin, runs on the phone. A spoofed sender with the exact company name cannot be told apart
 * from the real one; this catches the near copies and company messages from personal numbers.
 */
class SenderCheck(
    allBrands: List<Brand>,
) {
    private val brands = allBrands.filterNot { it.linksOnly }

    private class Name(
        val plain: String,
        val skeleton: String,
        val brand: Brand,
    )

    private class Keyword(
        val words: String,
        val brand: Brand,
    )

    private val names: List<Name> =
        brands.flatMap { b ->
            (listOf(b.name) + b.keywords + b.domains.map { RegistrableDomain.mainLabel(it) })
                .map(::compact)
                .filter { it.length >= MIN_NAME }
                .distinct()
                .map { Name(it, Lookalike.skeleton(it), b) }
        }

    private val exact: Set<String> = names.map { it.plain }.toSet()

    private val keywords: List<Keyword> =
        brands.flatMap { b ->
            (b.keywords + b.name)
                .map(::words)
                .filter { it.length >= MIN_NAME }
                .distinct()
                .map { Keyword(it, b) }
        }

    fun check(
        sender: String,
        text: String,
    ): SenderMatch {
        val s = sender.take(MAX_SENDER).trim()
        if (s.isEmpty()) return SenderMatch.NONE
        if (isPhoneNumber(s)) {
            if (s.count { it.isDigit() } < PERSONAL_MIN_DIGITS) return SenderMatch.NONE
            val brand = brandIn(text) ?: return SenderMatch(null, personalNumber = true)
            return SenderMatch(SenderSign.PERSONAL_NUMBER, brand, personalNumber = true)
        }
        val n = compact(s)
        // A company name cut by characters nobody sees ("ΕΛ" + zero-width space + "ΤΑ") looks exact but is not the company (H2).
        if (n in exact && HiddenText.insideWords(s)) {
            return SenderMatch(SenderSign.LOOKALIKE, names.first { it.plain == n }.brand)
        }
        if (n.length < MIN_NAME || n in exact || isBilingual(s)) return SenderMatch.NONE
        val skeleton = Lookalike.skeleton(n)
        // Same letters after mapping look-alike characters (digits, Greek, Cyrillic), but not the exact name.
        names.firstOrNull { it.skeleton == skeleton }?.let { return SenderMatch(SenderSign.LOOKALIKE, it.brand) }
        for (name in names) {
            val maxEdits =
                when {
                    name.plain.length >= LONG_NAME -> 2
                    name.plain.length >= TYPO_MIN -> 1
                    else -> 0
                }
            if (maxEdits == 0) continue
            val d = minOf(Lookalike.distance(n, name.plain), Lookalike.distance(skeleton, name.skeleton))
            if (d in 1..maxEdits) return SenderMatch(SenderSign.LOOKALIKE, name.brand)
        }
        return SenderMatch.NONE
    }

    /** The sender is shown as a name, not a phone number: the message speaks for that name. */
    fun isName(sender: String?): Boolean {
        val s = sender?.take(MAX_SENDER)?.trim().orEmpty()
        return s.isNotEmpty() && !isPhoneNumber(s)
    }

    /**
     * The company the message claims to come from (Phase 23): the sender name (exact or copied), else a
     * company named in the text. Null when none.
     */
    fun claimedBrand(
        sender: String?,
        text: String,
    ): Brand? {
        val s = sender?.take(MAX_SENDER)?.trim().orEmpty()
        if (s.isNotEmpty() && !isPhoneNumber(s)) {
            val n = compact(s)
            names.firstOrNull { it.plain == n }?.let { return it.brand }
            check(s, text).brand?.let { return it }
        }
        return brandIn(text)
    }

    /** First brand whose keyword stands as whole words in the text. */
    private fun brandIn(text: String): Brand? {
        val t = " " + words(text.take(MAX_TEXT)) + " "
        return keywords.firstOrNull { t.contains(" ${it.words} ") }?.brand
    }

    private companion object {
        const val MIN_NAME = 3
        const val TYPO_MIN = 6
        const val LONG_NAME = 9
        const val PERSONAL_MIN_DIGITS = 8
        const val MAX_SENDER = 100
        const val MAX_TEXT = 10_000
        private val numberChars = Regex("[+0-9 ()./-]+")
        private val separators = Regex("[\\s._-]+")
        private val nonWord = Regex("[^\\p{L}\\p{N}]+")

        fun isPhoneNumber(s: String): Boolean = numberChars.matches(s) && s.any { it.isDigit() }

        /**
         * Whole words in different alphabets, each word clean ("ΕΛΤΑ Courier", Fold trial 2026-12): a real company
         * name. Look-alike tricks mix alphabets or digits inside one word ("EΛTA", "E1TA").
         */
        fun isBilingual(s: String): Boolean {
            val words = TextNormalizer.normalizeAsWritten(s).split(nonWord).filter { it.isNotEmpty() }
            if (words.size < 2) return false
            val scripts =
                words.map { w ->
                    if (w.any { it.isDigit() } && w.any { it.isLetter() }) return false
                    val own = w.filter { it.isLetter() }.map { Character.UnicodeScript.of(it.code) }.toSet()
                    if (own.size > 1) return false
                    own.firstOrNull()
                }
            return scripts.filterNotNull().toSet().size > 1
        }

        /** Lower case, no accents, no spaces or separators: "Alpha Bank" → "alphabank". */
        fun compact(s: String): String = TextNormalizer.normalizeAsWritten(s).replace(separators, "")

        /** Lower case, no accents, words split by single spaces: "gov.gr" → "gov gr". */
        fun words(s: String): String = TextNormalizer.normalize(s).replace(nonWord, " ").trim()
    }
}
