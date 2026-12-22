package eu.lelaps.core.link

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.lists.Domains
import eu.lelaps.core.rules.Brand

/** Data the link check needs. All local; nothing leaves the phone. */
data class LinkContext(
    val threats: DomainSet = DomainSet.EMPTY,
    val newDomains: DomainSet = DomainSet.EMPTY,
    val shorteners: DomainSet = DomainSet.EMPTY,
    /** Extra shortener names from the global pack. */
    val shortenerNames: Set<String> = emptySet(),
    val brands: List<Brand> = emptyList(),
    val riskyTlds: Set<String> = emptySet(),
)

data class LinkResult(
    val url: FoundUrl,
    val verdict: Verdict,
    /** Final address after short-link expansion, if done. */
    val expandedTo: FoundUrl? = null,
    val brand: Brand? = null,
)

/** Expands short links. Only called when the user allows it (it sends the link to the short-link service). */
fun interface ShortLinkExpander {
    suspend fun expand(url: String): String?
}

/** plan F8: checks one link and gives 🟢 🟡 🔴 with reasons. */
class LinkChecker(
    private val context: () -> LinkContext,
    private val expander: ShortLinkExpander? = null,
) {
    /** [expand]: may open a short link to see where it leads (network; [checkText] limits how many). */
    suspend fun check(
        url: FoundUrl,
        expand: Boolean = true,
    ): LinkResult {
        val ctx = context()
        val base = checkLocal(url, ctx)
        if (base.level == RiskLevel.DANGER) return LinkResult(url, base.verdict(), brand = base.brand)
        if (expand && isShortener(url.host, ctx) && expander != null) {
            val target = expander.expand(url.normalized)?.let(UrlExtractor::parse)
            if (target != null && target.host != url.host) {
                val t = checkLocal(target, ctx)
                if (t.level != RiskLevel.SAFE) {
                    val reasons = listOf(ReasonCode.LINK_SHORTENED_TO_RISKY) + t.reasons
                    return LinkResult(
                        url,
                        Verdict(t.level, reasons.distinct(), UserAction.DO_NOT_TAP_LINK),
                        target,
                        t.brand,
                    )
                }
                return LinkResult(url, Verdict.SAFE, target, t.brand)
            }
        }
        return LinkResult(url, base.verdict(), brand = base.brand)
    }

    /**
     * Every link of a message, up to [MAX_LINKS]; short links are opened for the first [MAX_EXPANDED] only.
     * Security check M4: with only 10 checked, a scam link could hide behind 10 harmless ones. Links past the
     * limit are not checked one by one: the first of them is a caution ("too many links to check them all").
     */
    suspend fun checkText(text: String): List<LinkResult> {
        val links = UrlExtractor.extract(text)
        val ctx = context()
        var expanded = 0
        val checked =
            links.take(MAX_LINKS).map { url ->
                val shortLink = isShortener(url.host, ctx)
                val expand = shortLink && expanded < MAX_EXPANDED
                if (expand) expanded++
                check(url, expand)
            }
        val rest =
            links.getOrNull(MAX_LINKS)?.let {
                LinkResult(it, Verdict(RiskLevel.CAUTION, listOf(ReasonCode.LINK_TOO_MANY), UserAction.DO_NOT_TAP_LINK))
            }
        return checked + listOfNotNull(rest)
    }

    private class Signals {
        var level = RiskLevel.SAFE
        var score = 0
        val reasons = mutableListOf<ReasonCode>()
        var brand: Brand? = null

        fun danger(reason: ReasonCode) {
            level = RiskLevel.DANGER
            reasons += reason
        }

        fun weak(
            reason: ReasonCode,
            weight: Int,
        ) {
            score += weight
            reasons += reason
            if (level == RiskLevel.SAFE) level = RiskLevel.CAUTION
            if (score >= DANGER_SCORE) level = RiskLevel.DANGER
        }

        fun verdict() =
            Verdict(
                level,
                reasons.distinct(),
                if (level ==
                    RiskLevel.SAFE
                ) {
                    UserAction.NONE
                } else {
                    UserAction.DO_NOT_TAP_LINK
                },
            )
    }

    private fun checkLocal(
        url: FoundUrl,
        ctx: LinkContext,
    ): Signals {
        val s = Signals()
        // "paypal.com@evil.xyz", or a site hidden with invisible characters, "%2e" or a number IP (M1).
        if (url.hasUserInfo || url.disguised) s.danger(ReasonCode.LINK_HIDDEN_ADDRESS)
        if (url.isIp) {
            s.weak(ReasonCode.LINK_IP_ADDRESS, 2)
            if (url.scheme == "http" && LOGIN_WORDS.any { url.path.contains(it, ignoreCase = true) }) {
                s.weak(ReasonCode.LINK_HTTP_LOGIN, 1)
            }
            return s
        }
        val host = Domains.normalize(url.host) ?: url.host
        if (ctx.threats.match(host) != null) s.danger(ReasonCode.LINK_ON_BLOCKLIST)

        if (Lookalike.mixedScript(url.displayHost)) s.danger(ReasonCode.LINK_MIXED_SCRIPT)

        val look = Lookalike.check(host, url.displayHost, ctx.brands)
        s.brand = look.brand
        when (look.kind) {
            Lookalike.Kind.OFFICIAL -> return s.also { if (it.level != RiskLevel.DANGER) it.reasons.clear() }
            Lookalike.Kind.TYPO, Lookalike.Kind.HOMOGLYPH -> s.danger(ReasonCode.LINK_LOOKALIKE_BRAND)
            Lookalike.Kind.BRAND_ON_OTHER_DOMAIN -> {
                s.weak(ReasonCode.LINK_LOOKALIKE_BRAND, 2)
                // A brand name next to words like "login" or "verify" in the host is a classic phishing address.
                if (LOGIN_WORDS.any { host.contains(it) || url.path.contains(it, ignoreCase = true) }) {
                    s.weak(ReasonCode.LINK_LOOKALIKE_BRAND, 1)
                }
            }
            Lookalike.Kind.NONE -> Unit
        }
        if (Lookalike.hasNonAscii(url.displayHost)) s.weak(ReasonCode.LINK_PUNYCODE, 1)
        if (ctx.newDomains.containsExact(RegistrableDomain.of(host))) s.weak(ReasonCode.LINK_NEW_DOMAIN, 2)
        if (isShortener(host, ctx)) s.weak(ReasonCode.LINK_SHORTENED, 1)
        if (host.substringAfterLast('.') in ctx.riskyTlds) s.weak(ReasonCode.LINK_RISKY_TLD, 1)
        if (url.scheme == "http" && LOGIN_WORDS.any { url.path.contains(it, ignoreCase = true) }) {
            s.weak(ReasonCode.LINK_HTTP_LOGIN, 1)
        }
        if (isAppFile(url.path)) s.weak(ReasonCode.LINK_APP_FILE, 2)
        return s
    }

    /** "/update.apk", "/app.xapk?x=1": an Android app file. */
    private fun isAppFile(path: String): Boolean =
        path.substringBefore('?').substringBefore('#').lowercase().let { p -> APP_FILES.any { p.endsWith(it) } }

    private fun isShortener(
        host: String,
        ctx: LinkContext,
    ): Boolean = host in ctx.shortenerNames || ctx.shorteners.match(host) != null

    private companion object {
        const val DANGER_SCORE = 3
        const val MAX_LINKS = 100
        const val MAX_EXPANDED = 10
        val APP_FILES = listOf(".apk", ".xapk", ".apks")
        val LOGIN_WORDS =
            listOf(
                "login",
                "signin",
                "verify",
                "verification",
                "account",
                "secure",
                "update",
                "confirm",
                "support",
                "pay",
                "track",
            )
    }
}
