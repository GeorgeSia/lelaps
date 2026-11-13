package eu.lelaps.core.text

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.PatternCategory
import eu.lelaps.core.rules.ScamPattern
import java.text.Normalizer
import java.util.regex.PatternSyntaxException

/** Text in a form that patterns can match: lower case, no Greek accents, final sigma as sigma, single spaces. */
object TextNormalizer {
    private val marks = Regex("\\p{Mn}+")
    private val spaces = Regex("\\s+")

    fun normalize(text: String): String =
        Normalizer
            .normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(marks, "")
            .replace('ς', 'σ')
            .replace(spaces, " ")
            .trim()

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

/** Result of the pattern check (plan F10). */
data class TextMatch(
    val score: Int,
    val categories: Set<PatternCategory>,
    val patternIds: List<String>,
)

/** Matches messages against country + global scam patterns. Pure Kotlin, fast, works on every phone. */
class TextRules(
    patterns: List<ScamPattern>,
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

    fun match(text: String): TextMatch {
        val capped = text.take(MAX_TEXT)
        val norm = TextNormalizer.normalize(capped)
        val lang = TextNormalizer.language(capped)
        val hits =
            compiled.filter { c ->
                (c.pattern.language == "*" || c.pattern.language == lang) &&
                    c.all.all { it.containsMatchIn(norm) } &&
                    (c.any.isEmpty() || c.any.any { it.containsMatchIn(norm) })
            }
        return TextMatch(
            score = hits.sumOf { it.pattern.weight },
            categories = hits.map { it.pattern.category }.toSet(),
            patternIds = hits.map { it.pattern.id },
        )
    }

    companion object {
        private const val MAX_TEXT = 10_000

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

/**
 * Joins pattern score, link verdicts and AI result into one message verdict (plan F7 + F9 + F10).
 *
 * Rules:
 * - Any dangerous link → DANGER.
 * - Pattern score ≥ 3 → DANGER; ≥ 2 → CAUTION. Urgency alone (1) is not enough.
 * - A risky link (CAUTION) + any scam pattern → DANGER.
 * - AI "scam" with confidence ≥ 0.8 raises one level (SAFE → CAUTION, CAUTION → DANGER); never alone above CAUTION.
 * - Sender copies a company ("E1TA"): strong sign (2) → CAUTION alone, DANGER with any other sign.
 * - Company named but sent from a personal number: weak sign (1) → needs another sign.
 */
object MessageVerdict {
    fun combine(
        text: TextMatch,
        links: List<Verdict>,
        ai: AiResult?,
        sender: SenderMatch = SenderMatch.NONE,
    ): Verdict {
        val reasons = mutableListOf<ReasonCode>()
        if (sender.sign == SenderSign.LOOKALIKE) reasons += ReasonCode.SENDER_LOOKALIKE
        links.forEach { reasons += it.reasons }
        text.categories.forEach { reasons += TextRules.reasonOf(it) }
        if (sender.sign == SenderSign.PERSONAL_NUMBER) reasons += ReasonCode.SENDER_PERSONAL_NUMBER
        val linkLevel = links.maxOfOrNull { it.level.ordinal }?.let { RiskLevel.entries[it] } ?: RiskLevel.SAFE
        val nonUrgency = text.categories.any { it != PatternCategory.URGENCY } || sender.sign != null
        val score =
            text.score +
                when (sender.sign) {
                    SenderSign.LOOKALIKE -> LOOKALIKE_WEIGHT
                    SenderSign.PERSONAL_NUMBER -> PERSONAL_NUMBER_WEIGHT
                    null -> 0
                }
        var level =
            when {
                linkLevel == RiskLevel.DANGER -> RiskLevel.DANGER
                score >= DANGER_SCORE -> RiskLevel.DANGER
                linkLevel == RiskLevel.CAUTION && nonUrgency -> RiskLevel.DANGER
                score >= CAUTION_SCORE && nonUrgency -> RiskLevel.CAUTION
                linkLevel == RiskLevel.CAUTION -> RiskLevel.CAUTION
                else -> RiskLevel.SAFE
            }
        if (ai != null && ai.isScam && ai.confidence >= AI_MIN_CONFIDENCE) {
            reasons += ReasonCode.TEXT_AI_SCAM
            level =
                when (level) {
                    RiskLevel.SAFE -> RiskLevel.CAUTION
                    else -> RiskLevel.DANGER
                }
        }
        val action =
            when {
                level == RiskLevel.SAFE -> UserAction.NONE
                links.isNotEmpty() -> UserAction.DO_NOT_TAP_LINK
                PatternCategory.FAMILY_NEW_NUMBER in text.categories -> UserAction.DO_NOT_REPLY
                else -> UserAction.DELETE_MESSAGE
            }
        return Verdict(level, if (level == RiskLevel.SAFE) emptyList() else reasons.distinct(), action)
    }

    private const val DANGER_SCORE = 3
    private const val CAUTION_SCORE = 2
    private const val LOOKALIKE_WEIGHT = 2
    private const val PERSONAL_NUMBER_WEIGHT = 1
    private const val AI_MIN_CONFIDENCE = 0.8f
}
