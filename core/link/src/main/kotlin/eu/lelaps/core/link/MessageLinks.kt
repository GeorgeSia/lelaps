package eu.lelaps.core.link

/**
 * Phase 30: sites of a dangerous message's links, blocked for a while so that tapping the link later shows a Lelaps
 * warning instead of the site. Never big shared sites (one bad page there must not block the whole service), never a
 * company's real site, never the short-link service itself (only where the short link leads, if known), never a
 * public ending or hosting service ("com.gr", "github.io": a crafted message must not stop every site under it).
 */
object MessageLinks {
    const val BLOCK_DAYS = 7

    private val shared =
        listOf(
            "google.com",
            "google.gr",
            "goo.gl",
            "forms.gle",
            "g.co",
            "youtube.com",
            "youtu.be",
            "gmail.com",
            "facebook.com",
            "fb.com",
            "fb.me",
            "instagram.com",
            "whatsapp.com",
            "wa.me",
            "messenger.com",
            "t.me",
            "telegram.org",
            "telegram.me",
            "viber.com",
            "apple.com",
            "icloud.com",
            "microsoft.com",
            "live.com",
            "outlook.com",
            "office.com",
            "linkedin.com",
            "x.com",
            "twitter.com",
            "tiktok.com",
            "amazon.com",
            "wikipedia.org",
            "gov.gr",
            "europa.eu",
        )

    fun toBlock(
        links: List<LinkResult>,
        shorteners: Collection<String>,
    ): List<String> =
        links
            .mapNotNull { r ->
                val host = site(r.url.host)
                val target = r.expandedTo?.host?.let(::site)
                when {
                    target != null && target != host -> target.takeUnless { official(it, r) }
                    within(host, shorteners) -> null
                    official(host, r) -> null
                    else -> host
                }
            }.filterNot { within(it, shared) || RegistrableDomain.isSuffix(it) }
            .distinct()

    private fun site(host: String) = host.lowercase().trimEnd('.').removePrefix("www.")

    private fun official(
        host: String,
        r: LinkResult,
    ) = r.brand?.domains?.let { within(host, it) } == true

    private fun within(
        host: String,
        domains: Collection<String>,
    ) = domains.any { d -> host == d || host.endsWith(".$d") }
}
