package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.PatternCategory
import eu.lelaps.core.rules.ScamPattern
import java.text.Normalizer
import java.util.regex.PatternSyntaxException

/**
 * Text in a form that patterns can match: lower case, no Greek accents, final sigma as sigma, single spaces.
 * Hidden characters are removed and look-alike letters become plain letters of the word's alphabet (H2).
 */
object TextNormalizer {
    private val marks = Regex("\\p{Mn}+")
    private val spaces = Regex("[\\s\\p{Z}]+")

    fun normalize(text: String): String = tidy(Scripts.fold(plain(text)))

    /** Like [normalize], but letters keep their alphabet: for names, where mixing alphabets is the trick to find. */
    fun normalizeAsWritten(text: String): String = tidy(plain(text))

    private fun tidy(text: String): String = text.replace('ς', 'σ').replace(spaces, " ").trim()

    /**
     * Hidden characters inside words, or letters from another alphabet that only look the same: a trick. A first
     * letter from the other keyboard layout alone is a slip ([Scripts.disguises]).
     */
    fun hidesLetters(text: String): Boolean = HiddenText.insideWords(text) || Scripts.disguises(plain(text))

    private fun plain(text: String): String =
        Normalizer.normalize(HiddenText.reveal(text).lowercase(), Normalizer.Form.NFD).replace(marks, "")

    /** For regex sources: remove accents only. Lower-casing would turn "\\S" into "\\s". */
    fun normalizePattern(pattern: String): String =
        Normalizer.normalize(pattern, Normalizer.Form.NFD).replace(marks, "").replace('ς', 'σ')

    /** Rough language guess: Greek letters present → "el", else "en". */
    fun language(text: String): String {
        val greek = text.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.GREEK }
        val letters = text.count { it.isLetter() }
        return if (letters > 0 && greek * 3 >= letters) "el" else "en"
    }
}

/** Result of the pattern check (plan F10) plus the request signs of Phase 22. */
data class TextMatch(
    val score: Int,
    val categories: Set<PatternCategory>,
    val patternIds: List<String>,
    /** Strong signs: weight-2 patterns count 1, weight-3 ("almost sure") patterns count 2. Urgency is never strong. */
    val strong: Int = 0,
    /** Weak signs: weight-1 patterns and urgency. */
    val weak: Int = 0,
    /** The text asks the reader to pay, tap, log in, give a code or card, call, reply… ([Requests]). */
    val asksAction: Boolean = false,
    /** "Never share this code" warning (real one-time codes and bank notices). */
    val saysNeverShare: Boolean = false,
    /** The request is sensitive: pay, tap / log in / verify, code, card, IBAN, install, transfer ([Requests]). */
    val asksSensitive: Boolean = false,
    /**
     * An unsubscribe line ("Για την απεγγραφή…", "Unsubscribe") in a text that asks nothing sensitive beyond a
     * prize draw's "claim" / "click": real marketing must offer one by law. Scams that ask to pay do not get it.
     */
    val saysOptOut: Boolean = false,
    /** The text hides letters or uses look-alike letters from another alphabet inside words (H2). */
    val hidden: Boolean = false,
)

/** Matches messages against country + global scam patterns. Pure Kotlin, fast, works on every phone. */
class TextRules(
    private val patterns: List<ScamPattern>,
) {
    private data class Compiled(
        val pattern: ScamPattern,
        val all: List<Regex>,
        val any: List<Regex>,
    )

    private val compiled: List<Compiled> =
        patterns.mapNotNull { p ->
            try {
                Compiled(
                    p,
                    p.all.map { Regex(TextNormalizer.normalizePattern(it), RegexOption.IGNORE_CASE) },
                    p.any.map { Regex(TextNormalizer.normalizePattern(it), RegexOption.IGNORE_CASE) },
                )
            } catch (_: PatternSyntaxException) {
                null
            }
        }

    /** Greek patterns folded for Greeklish text ([Greeklish.pattern]); built on first Greeklish message. */
    private val greeklish: List<Compiled> by lazy {
        patterns.filter { it.language == GREEK }.mapNotNull { p ->
            try {
                fun fold(source: String) =
                    Regex(Greeklish.pattern(TextNormalizer.normalizePattern(source)), RegexOption.IGNORE_CASE)
                Compiled(p, p.all.map(::fold), p.any.map(::fold))
            } catch (_: PatternSyntaxException) {
                null
            }
        }
    }

    private fun Compiled.matches(text: String) =
        all.all { it.containsMatchIn(text) } && (any.isEmpty() || any.any { it.containsMatchIn(text) })

    fun match(text: String): TextMatch {
        val capped = text.take(MAX_TEXT)
        val norm = TextNormalizer.normalize(capped)
        // On the cleaned text: look-alike letters must not move a Greek message to the English patterns.
        val lang = TextNormalizer.language(norm)
        // Greek in Latin letters: the Greek patterns and requests also run, on the folded text.
        val folded = if (lang != GREEK && Greeklish.looks(norm)) Greeklish.skeleton(norm) else null
        val direct =
            compiled.filter { c ->
                (c.pattern.language == "*" || c.pattern.language == lang) && c.matches(norm)
            }
        val viaGreeklish =
            folded?.let { f -> greeklish.filter { c -> direct.none { it.pattern.id == c.pattern.id } && c.matches(f) } }
        val hits = direct + viaGreeklish.orEmpty()
        val asksSensitive = Requests.asksSensitive(norm) || folded?.let(Requests::asksSensitiveGreeklish) == true
        val asksAction = Requests.asksAction(norm) || folded?.let(Requests::asksActionGreeklish) == true
        val saysNeverShare = Requests.saysNeverShare(norm) || folded?.let(Requests::saysNeverShareGreeklish) == true
        val saysOptOut =
            (Requests.saysOptOut(norm) && !Requests.asksSensitiveBeyondPromo(norm)) ||
                folded?.let(Requests::saysOptOutGreeklish) == true
        val (weakHits, strongHits) =
            hits.partition { it.pattern.weight < STRONG_WEIGHT || it.pattern.category == PatternCategory.URGENCY }
        return TextMatch(
            score = hits.sumOf { it.pattern.weight },
            categories = hits.map { it.pattern.category }.toSet(),
            patternIds = hits.map { it.pattern.id },
            strong = strongHits.sumOf { if (it.pattern.weight >= SURE_WEIGHT) 2 else 1 },
            weak = weakHits.size,
            asksAction = asksAction,
            saysNeverShare = saysNeverShare,
            asksSensitive = asksSensitive,
            saysOptOut = saysOptOut,
            hidden = TextNormalizer.hidesLetters(capped),
        )
    }

    companion object {
        private const val GREEK = "el"
        private const val MAX_TEXT = 10_000
        private const val STRONG_WEIGHT = 2
        private const val SURE_WEIGHT = 3

        fun reasonOf(category: PatternCategory): ReasonCode =
            when (category) {
                PatternCategory.COURIER -> ReasonCode.TEXT_PATTERN_COURIER
                PatternCategory.BANK -> ReasonCode.TEXT_PATTERN_BANK
                PatternCategory.GOV_TAX -> ReasonCode.TEXT_PATTERN_GOV_TAX
                PatternCategory.UTILITY -> ReasonCode.TEXT_PATTERN_UTILITY
                PatternCategory.FAMILY_NEW_NUMBER -> ReasonCode.TEXT_PATTERN_FAMILY_NEW_NUMBER
                PatternCategory.PRIZE -> ReasonCode.TEXT_PATTERN_PRIZE
                PatternCategory.INVESTMENT -> ReasonCode.TEXT_PATTERN_INVESTMENT
                PatternCategory.URGENCY -> ReasonCode.TEXT_URGENCY
                PatternCategory.PAYMENT_METHOD -> ReasonCode.TEXT_PATTERN_PAYMENT_METHOD
            }
    }
}

/** Optional on-device AI check (plan F9). Returns null when not available, so callers fall back to rules. */
fun interface AiTextClassifier {
    suspend fun classify(text: String): AiResult?
}

data class AiResult(
    val isScam: Boolean,
    /** 0..1 */
    val confidence: Float,
)

/** What the message's links say beyond their own verdicts. */
data class LinkFacts(
    /** The message has at least one link. */
    val any: Boolean,
    /** Every link is safe and at least one is the official site of a known company: a sign against a scam. */
    val official: Boolean = false,
)

/**
 * Joins all signs into one message verdict (plan F7 + F9 + F10; evidence model of Phase 22).
 *
 * Signs:
 * - Proof → 🔴 at once: a dangerous link (scam list, "@" trick, mixed alphabets, look-alike company site);
 *   Phase 26: a link to a site made in the last days, sent by a personal number (not a saved contact).
 * - Strong (2 points): risky link with a company name, a new site or an app file; weight-2 pattern;
 *   AI "scam" ≥ 0.8; Lelaps' text model when sure, or above its lower limit next to any other sign.
 *   Weight-3 pattern and a sender that copies a company ("E1TA") count as two strong signs.
 *   Hidden or look-alike letters inside words (H2) are one strong sign; a first letter typed in the other keyboard
 *   layout ("Eάν") is not.
 * - Weak (1 point): other risky links (IP, short link, risky ending…); weight-1 and urgency patterns;
 *   a company named by a personal number; a bank account abroad next to "act fast" words (Phase 23).
 * - Phase 23: a local company with a bank account abroad counts as two strong signs; a payment-method pattern
 *   or a bank account number is a request, and the action is "Do not pay".
 * - Against: all links safe and one is a company's official site; "never share this code" without any link;
 *   an unsubscribe line from a named sender in a message that asks nothing sensitive (real marketing must
 *   have one by law and comes from a registered sender name).
 * - Request: the text asks to pay, tap, log in, give a code or card, call, reply…, or has a link that is not official.
 *
 * Levels:
 * - 🔴 proof, or a request + at least one strong sign + 4 points.
 * - 🟡 a request + (a strong sign or two weak signs); or no request but two strong signs.
 * - One weak sign alone never alerts. A sign against lowers 🔴 (without proof) to 🟡 and 🟡 to 🟢.
 */
object MessageVerdict {
    fun combine(
        text: TextMatch,
        links: List<Verdict>,
        ai: AiResult?,
        sender: SenderMatch = SenderMatch.NONE,
        facts: LinkFacts = LinkFacts(any = links.isNotEmpty()),
        /** Lelaps' text model: LIKELY counts as a strong sign only next to another sign, SURE also alone. */
        model: ModelSign = ModelSign.NONE,
        /** Bank accounts abroad (Phase 23.3). */
        iban: IbanSign = IbanSign.NONE,
        /** The sender is shown as a name ("AVIN"), as real bulk marketing is; false for numbers and pasted text. */
        namedSender: Boolean = false,
    ): Verdict {
        val reasons = mutableListOf<ReasonCode>()
        if (sender.sign == SenderSign.LOOKALIKE) reasons += ReasonCode.SENDER_LOOKALIKE
        links.forEach { reasons += it.reasons }
        text.categories.forEach { reasons += TextRules.reasonOf(it) }
        if (text.hidden) reasons += ReasonCode.TEXT_HIDDEN_LETTERS
        when (iban) {
            IbanSign.FOREIGN_FOR_COMPANY -> reasons += ReasonCode.TEXT_IBAN_FOREIGN_FOR_COMPANY
            IbanSign.FOREIGN -> reasons += ReasonCode.TEXT_IBAN_FOREIGN
            IbanSign.NONE -> Unit
        }
        if (sender.sign == SenderSign.PERSONAL_NUMBER) reasons += ReasonCode.SENDER_PERSONAL_NUMBER

        val newSiteFromNumber =
            sender.personalNumber &&
                links.any { it.level == RiskLevel.CAUTION && ReasonCode.LINK_NEW_DOMAIN in it.reasons }
        val proof = links.any { it.level == RiskLevel.DANGER } || newSiteFromNumber
        // Friends send Revolut / N26 / Wise accounts all the time: an account abroad counts only with pressure.
        val foreignWithPressure = iban == IbanSign.FOREIGN && PatternCategory.URGENCY in text.categories
        val riskyLinks = links.filter { it.level == RiskLevel.CAUTION }
        val strongLinks = riskyLinks.count { v -> v.reasons.any { it in STRONG_LINK_REASONS } }
        val aiScam = ai != null && ai.isScam && ai.confidence >= AI_MIN_CONFIDENCE
        if (aiScam) reasons += ReasonCode.TEXT_AI_SCAM
        val strongOther =
            text.strong + strongLinks + (if (aiScam) 1 else 0) + (if (sender.sign == SenderSign.LOOKALIKE) 2 else 0) +
                (if (iban == IbanSign.FOREIGN_FOR_COMPANY) 2 else 0) + (if (text.hidden) 1 else 0)
        val weak =
            text.weak + (riskyLinks.size - strongLinks) + (if (sender.sign == SenderSign.PERSONAL_NUMBER) 1 else 0) +
                (if (foreignWithPressure) 1 else 0)
        // "Act fast" words are too common to back up the model (QA A29 "Urgent! Call me back").
        val weakBesidesUrgency = weak - if (PatternCategory.URGENCY in text.categories) 1 else 0
        val otherSigns = strongOther + weakBesidesUrgency > 0
        // Alone, even a sure model needs a sensitive request or a link: "call me" / "reply" are everyday words.
        val modelCounts =
            when (model) {
                ModelSign.SURE -> otherSigns || text.asksSensitive || facts.any
                ModelSign.LIKELY -> otherSigns
                ModelSign.NONE -> false
            }
        if (modelCounts) reasons += ReasonCode.TEXT_MODEL
        val strong = strongOther + if (modelCounts) 1 else 0
        val points = 2 * strong + weak
        // Gemini Nano is an extra on some phones: it can help reach 🟡, never 🔴 (plan 22.8).
        val pointsWithoutAi = points - if (aiScam) 2 else 0
        // The payment-method pattern already holds its request ("pay with…", "send the codes").
        // A bank account number in the text is a request to pay.
        val asksPayment = PatternCategory.PAYMENT_METHOD in text.categories || iban != IbanSign.NONE
        val asks = text.asksAction || asksPayment || (facts.any && !facts.official)
        // Scams copy unsubscribe lines too: one helps only a named sender's message that asks nothing sensitive.
        val optOutCounts = text.saysOptOut && namedSender && !asksPayment
        val against = facts.official || (text.saysNeverShare && !facts.any) || optOutCounts

        var level =
            when {
                proof -> RiskLevel.DANGER
                asks && strong >= 1 && pointsWithoutAi >= DANGER_POINTS -> RiskLevel.DANGER
                asks && (strong >= 1 || weak >= 2) -> RiskLevel.CAUTION
                !asks && strong >= 2 -> RiskLevel.CAUTION
                else -> RiskLevel.SAFE
            }
        if (against && !proof) level = RiskLevel.entries[maxOf(0, level.ordinal - 1)]

        val action =
            when {
                level == RiskLevel.SAFE -> UserAction.NONE
                asksPayment -> UserAction.DO_NOT_PAY
                links.isNotEmpty() -> UserAction.DO_NOT_TAP_LINK
                PatternCategory.FAMILY_NEW_NUMBER in text.categories -> UserAction.DO_NOT_REPLY
                else -> UserAction.DELETE_MESSAGE
            }
        return Verdict(level, if (level == RiskLevel.SAFE) emptyList() else reasons.distinct(), action)
    }

    private val STRONG_LINK_REASONS =
        setOf(
            ReasonCode.LINK_LOOKALIKE_BRAND,
            ReasonCode.LINK_NEW_DOMAIN,
            ReasonCode.LINK_SHORTENED_TO_RISKY,
            ReasonCode.LINK_APP_FILE,
            ReasonCode.LINK_TOO_MANY,
        )
    private const val DANGER_POINTS = 4
    private const val AI_MIN_CONFIDENCE = 0.8f
}
