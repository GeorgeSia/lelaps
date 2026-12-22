package eu.lelaps.core.text

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkResult
import eu.lelaps.core.rules.Brand

data class MessageResult(
    val verdict: Verdict,
    val links: List<LinkResult>,
    /** The company a risky message claims to be from (Phase 23.4); null when safe or none. */
    val company: Brand? = null,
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
    /**
     * [senderName] is the name or number shown in the notification; null when the user pasted the text.
     * Only the first [MAX_CHARS] characters are checked (security check L5: a 120,000-character share froze Check).
     */
    suspend fun check(
        whole: String,
        senderName: String? = null,
        ai: AiTextClassifier? = null,
    ): MessageResult {
        val message = whole.take(MAX_CHARS)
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
        val named = sender.isName(senderName)
        val base = MessageVerdict.combine(textMatch, verdicts, null, senderMatch, facts, modelSays, iban, named)
        // The AI step can only raise the level; skip it when the rules already found danger.
        val verdict =
            if (ai == null || base.level == RiskLevel.DANGER || message.length < MIN_AI_LENGTH) {
                base
            } else {
                MessageVerdict.combine(
                    textMatch,
                    verdicts,
                    ai.classify(message),
                    senderMatch,
                    facts,
                    modelSays,
                    iban,
                    named,
                )
            }
        return withCompany(MessageResult(verdict, linkResults), senderName, message)
    }

    /**
     * Phase 23.4: the one action becomes "Call <company> yourself" when a risky message names or copies a company
     * with an official number. Order: sender name, a copied company site, a company named in the text.
     * A company only named in the text counts for a phone number or pasted text, not for another named sender:
     * a fuel station's prize draw that lists "free Vodafone TV" must not say "Call Vodafone" (trial 2026-12-11).
     */
    private fun withCompany(
        result: MessageResult,
        senderName: String?,
        message: String,
    ): MessageResult {
        if (result.verdict.level == RiskLevel.SAFE) return result
        val company =
            sender.claimedBrand(senderName, "")
                ?: result.links.firstOrNull { it.verdict.level != RiskLevel.SAFE && it.brand != null }?.brand
                ?: sender.claimedBrand(null, message).takeUnless { sender.isName(senderName) }
                ?: return result
        val action = if (company.phone != null) UserAction.CALL_COMPANY else result.verdict.action
        return result.copy(verdict = result.verdict.copy(action = action), company = company)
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

    companion object {
        /** Far more than any SMS, chat message or email preview. */
        const val MAX_CHARS = 20_000
        private const val MIN_AI_LENGTH = 20
    }
}
