package eu.lelaps.core.link

import eu.lelaps.core.common.RiskLevel

/**
 * Phase 30: sites of a dangerous message's links, blocked for a while so that tapping the link later shows a Lelaps
 * warning instead of the site. Never big shared sites (one bad page there must not block the whole service), never a
 * company's real site, never the short-link service itself (only where the short link leads, if known), never a
 * public ending or hosting service ("com.gr", "github.io": a crafted message must not stop every site under it).
 */
object MessageLinks {
    const val BLOCK_DAYS = 7

    /**
     * Big shared sites and the services apps and websites run on (security check H1): a scam message with
     * "fcm.googleapis.com" or "whatsapp.net" must not stop push messages or WhatsApp for a week. A scam page
     * on one of them still gets the message's alert; only the site stop is skipped.
     */
    private val shared: Set<String> =
        listOf(
            // Google
            "google.com google.gr goo.gl forms.gle g.co youtube.com youtu.be gmail.com googleapis.com gstatic.com " +
                "googleusercontent.com ggpht.com googlevideo.com ytimg.com gvt1.com gvt2.com android.com " +
                "firebaseio.com firebasestorage.app page.link withgoogle.com",
            // Meta
            "facebook.com fb.com fb.me instagram.com whatsapp.com whatsapp.net wa.me messenger.com m.me fbcdn.net " +
                "facebook.net fbsbx.com cdninstagram.com threads.net meta.com",
            // Apple, Microsoft
            "apple.com icloud.com me.com mzstatic.com icloud-content.com apple-cloudkit.com cdn-apple.com " +
                "aaplimg.com microsoft.com live.com outlook.com hotmail.com office.com office.net office365.com " +
                "microsoftonline.com sharepoint.com onedrive.com 1drv.ms aka.ms skype.com msn.com bing.com " +
                "windows.com windows.net windowsupdate.com azure.com azureedge.net azurefd.net xbox.com",
            // Amazon, content networks, code and file sharing
            "amazon.com amazon.de amazon.co.uk amazon.fr amazon.it amazon.es amazonaws.com cloudfront.net " +
                "media-amazon.com ssl-images-amazon.com awsstatic.com cloudflare.com cloudflare.net " +
                "cloudflare-dns.com akamai.net akamaiedge.net akamaihd.net akamaized.net edgekey.net edgesuite.net " +
                "fastly.net fastlylb.net jsdelivr.net unpkg.com cdnjs.com github.com githubusercontent.com " +
                "githubassets.com gitlab.com bitbucket.org dropbox.com dropboxusercontent.com db.tt box.com " +
                "wetransfer.com we.tl mega.nz mega.io docusign.com docusign.net",
            // Chat, social, forms, other big services
            "t.me telegram.org telegram.me viber.com signal.org signal.me discord.com discord.gg discordapp.com " +
                "discordapp.net snapchat.com linkedin.com licdn.com x.com twitter.com twimg.com t.co tiktok.com " +
                "tiktokcdn.com tiktokv.com pinterest.com pinimg.com reddit.com redd.it redditmedia.com tumblr.com " +
                "zoom.us zoom.com slack.com line.me typeform.com jotform.com surveymonkey.com canva.com " +
                "notion.so yahoo.com yimg.com ebay.com netflix.com spotify.com samsung.com xiaomi.com huawei.com " +
                "adobe.com booking.com airbnb.com mozilla.org wikipedia.org wikimedia.org",
            // Governments
            "gov.gr europa.eu gov.cy gov.uk gouv.fr bund.de gv.at gov.it gob.es gov.pt gov.ie gov.pl gov.ro " +
                "gov.bg gov.hr gov.si gov.sk gov.cz gov.hu gov.lv gov.mt belgium.be overheid.nl admin.ch",
        ).flatMap { it.split(' ') }.toSet()

    /**
     * Sites to stop for [BLOCK_DAYS] after a dangerous message. When some links are risky, only those: the
     * others are often real sites added to look genuine. Links that look safe count only in messages from a
     * listed messaging app ([listedApp]); any other app that posts chat notifications could fake one.
     */
    fun toBlock(
        links: List<LinkResult>,
        shorteners: Collection<String>,
        listedApp: Boolean = true,
    ): List<String> {
        val risky = links.filter { it.verdict.level != RiskLevel.SAFE }
        val candidates =
            when {
                risky.isNotEmpty() -> risky
                listedApp -> links
                else -> emptyList()
            }
        return candidates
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
    }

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
