package eu.lelaps.core.text

/** What the bank account numbers in a message say (Phase 23.3). */
enum class IbanSign {
    NONE,

    /** An account in another country: normal between friends (Revolut, N26, Wise); a weak sign only with pressure. */
    FOREIGN,

    /** A local company is named, but the account is abroad: a strong sign. */
    FOREIGN_FOR_COMPANY,
}

/**
 * Finds bank account numbers (IBAN) in a message (Phase 23.3). Only numbers with the right length for their
 * country and correct check digits (ISO 13616, mod 97) count, so codes and phone numbers are ignored.
 * Runs on the phone; the numbers are never stored or sent.
 */
object Iban {
    /** Country (first two letters) of each valid IBAN in [text], in order. */
    fun countries(text: String): List<String> {
        val upper = text.take(MAX_TEXT).uppercase()
        val found = mutableListOf<String>()
        var next = 0
        for (match in start.findAll(upper)) {
            val at = match.range.first
            if (at < next) continue
            val end = read(upper, at) ?: continue
            found += upper.substring(at, at + 2)
            next = end
        }
        return found
    }

    /** End index of a valid IBAN starting at [at], or null. Single spaces between characters are allowed. */
    private fun read(
        text: String,
        at: Int,
    ): Int? {
        val length = LENGTHS[text.substring(at, at + 2)] ?: return null
        val iban = StringBuilder()
        var i = at
        while (i < text.length && iban.length < length) {
            val c = text[i]
            when {
                c in 'A'..'Z' || c in '0'..'9' -> iban.append(c)
                c == ' ' && i + 1 < text.length && text[i + 1] != ' ' && iban.isNotEmpty() -> Unit
                else -> break
            }
            i++
        }
        val afterOk = i >= text.length || !(text[i] in 'A'..'Z' || text[i] in '0'..'9')
        return i.takeIf { iban.length == length && afterOk && valid(iban.toString()) }
    }

    /** Check digits: move the first four characters to the end, letters → 10..35, remainder of 97 must be 1. */
    private fun valid(iban: String): Boolean {
        var rest = 0
        for (c in iban.drop(4) + iban.take(4)) {
            val value =
                when (c) {
                    in '0'..'9' -> c - '0'
                    in 'A'..'Z' -> c - 'A' + LETTER_BASE
                    else -> return false
                }
            rest = if (value >= LETTER_BASE) (rest * 100 + value) % MOD else (rest * 10 + value) % MOD
        }
        return rest == 1
    }

    private const val MAX_TEXT = 10_000
    private const val LETTER_BASE = 10
    private const val MOD = 97

    /** Possible start: two letters + two digits, not inside a longer word. */
    private val start = Regex("(?<![A-Z0-9])[A-Z]{2}[0-9]{2}")

    /** IBAN length per country (SWIFT IBAN registry). */
    private val LENGTHS: Map<String, Int> =
        (
            "AD24 AE23 AL28 AT20 AZ28 BA20 BE16 BG22 BH22 BR29 BY28 CH21 CR22 CY28 CZ24 DE22 DK18 DO28 EE20 EG29 " +
                "ES24 FI18 FO18 FR27 GB22 GE22 GI23 GL18 GR27 GT28 HR21 HU28 IE22 IL23 IQ23 IS26 IT27 JO30 KW30 " +
                "KZ20 LB28 LC32 LI21 LT20 LU20 LV21 MC27 MD24 ME22 MK19 MR27 MT31 MU30 NL18 NO15 PK24 PL28 PS29 " +
                "PT25 QA29 RO24 RS22 SA24 SC31 SE24 SI19 SK24 SM27 ST25 SV28 TL23 TN24 TR26 UA29 VA22 VG24 XK20"
        ).split(' ').associate { it.take(2) to it.drop(2).toInt() }
}
