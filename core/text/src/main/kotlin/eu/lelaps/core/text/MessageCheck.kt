package eu.lelaps.core.text

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkResult

data class MessageResult(
    val verdict: Verdict,
    val links: List<LinkResult>,
)

/**
 * The whole message check without Android (plan F7 + F9 + F10): links, text patterns, sender name, optional AI.
 * The app (`MessageAnalyzer`) and the PC harness (`tools/msg-corpus`) both use it, so the harness measures exactly
 * what runs on the phone.
 */
class MessageCheck(
    private val links: LinkChecker,
    private val text: TextRules,
    private val sender: SenderCheck,
    private val model: TextModel? = null,
    /** The phone's country (region pack, e.g. "GR"): bank accounts elsewhere are a sign (Phase 23.3). */
    private val homeCountry: String? = null,
) {
    /** [senderName] is the name or number shown in the notification; null when the user pasted the text. */
    suspend fun check(
        message: String,
        senderName: String? = null,
        ai: AiTextClassifier? = null,
    ): MessageResult {
        val linkResults = links.checkText(message)
        // Only a link (pasted in Check, or a QR code): the user asks about the link itself, so it keeps its verdict.
        linkResults.singleOrNull()?.takeIf { message.trim() == it.url.raw.trim() }?.let {
            return MessageResult(it.verdict, linkResults)
        }
        val verdicts = linkResults.map { it.verdict }
        val textMatch = text.match(message)
        val senderMatch = senderName?.let { sender.check(it, message) } ?: SenderMatch.NONE
        val facts = factsOf(linkResults)
        val modelSays = model?.signOf(message) ?: ModelSign.NONE
        val iban = ibanSign(message, senderName)
        val base = MessageVerdict.combine(textMatch, verdicts, null, senderMatch, facts, modelSays, iban)
        // The AI step can only raise the level; skip it when the rules already found danger.
        if (ai == null || base.level == RiskLevel.DANGER || message.length < MIN_AI_LENGTH) {
            return MessageResult(base, linkResults)
        }
        val aiResult = ai.classify(message)
        return MessageResult(
            MessageVerdict.combine(textMatch, verdicts, aiResult, senderMatch, facts, modelSays, iban),
            linkResults,
        )
    }

    private fun ibanSign(
        message: String,
        senderName: String?,
    ): IbanSign {
        val home = homeCountry ?: return IbanSign.NONE
        val abroad = Iban.countries(message).filter { it != home }
        if (abroad.isEmpty()) return IbanSign.NONE
        val company = sender.claimedBrand(senderName, message)
        val paidAtHome = company?.ibanCountries.orEmpty()
        return if (paidAtHome.isNotEmpty() && abroad.any { it !in paidAtHome }) {
            IbanSign.FOREIGN_FOR_COMPANY
        } else {
            IbanSign.FOREIGN
        }
    }

    private fun factsOf(links: List<LinkResult>): LinkFacts {
        val allSafe = links.all { it.verdict.level == RiskLevel.SAFE }
        return LinkFacts(any = links.isNotEmpty(), official = allSafe && links.any { it.brand != null })
    }

    private companion object {
        const val MIN_AI_LENGTH = 20
    }
}
