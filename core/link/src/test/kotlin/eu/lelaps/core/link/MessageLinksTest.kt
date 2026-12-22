package eu.lelaps.core.link

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.rules.Brand
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageLinksTest {
    private fun link(
        url: String,
        level: RiskLevel = RiskLevel.CAUTION,
        brand: Brand? = null,
        expandedTo: String? = null,
    ) = LinkResult(
        UrlExtractor.parse(url)!!,
        Verdict(level),
        expandedTo?.let { UrlExtractor.parse(it) },
        brand,
    )

    private val shorteners = listOf("bit.ly")

    @Test
    fun `blocks the site of each link`() {
        assertEquals(
            listOf("qwzkt.info"),
            MessageLinks.toBlock(listOf(link("https://www.qwzkt.info/Ab12")), shorteners),
        )
    }

    @Test
    fun `never blocks big shared sites`() {
        val links =
            listOf(link("https://docs.google.com/forms/x"), link("https://wa.me/306900000000"), link("https://t.me/x"))
        assertEquals(emptyList<String>(), MessageLinks.toBlock(links, shorteners))
    }

    @Test
    fun `never blocks a company's real site`() {
        val bank = Brand(name = "Bank", domains = listOf("bank.gr"))
        assertEquals(
            emptyList<String>(),
            MessageLinks.toBlock(listOf(link("https://bank.gr", RiskLevel.SAFE, bank)), shorteners),
        )
    }

    @Test
    fun `short links block where they lead, not the short-link service`() {
        assertEquals(
            listOf("evil.xyz"),
            MessageLinks.toBlock(listOf(link("https://bit.ly/a", expandedTo = "https://evil.xyz/p")), shorteners),
        )
        assertEquals(emptyList<String>(), MessageLinks.toBlock(listOf(link("https://bit.ly/a")), shorteners))
    }

    @Test
    fun `each site once`() {
        val links = listOf(link("https://evil.xyz/1"), link("http://EVIL.xyz/2"))
        assertEquals(listOf("evil.xyz"), MessageLinks.toBlock(links, shorteners))
    }

    @Test
    fun `never blocks a whole country ending or hosting service`() {
        val links =
            listOf(
                link("http://com.gr/x"),
                link("http://co.uk/x"),
                link("https://github.io/x"),
                link("https://web.app/x"),
                link("https://edu.au/x"),
            )
        assertEquals(emptyList<String>(), MessageLinks.toBlock(links, shorteners))
    }

    @Test
    fun `never blocks services that whole apps and sites depend on`() {
        // Security check H1: one scam SMS with these links stopped push messages for all apps and WhatsApp.
        val hosts =
            listOf(
                "googleapis.com",
                "fcm.googleapis.com",
                "firebasestorage.googleapis.com",
                "gstatic.com",
                "whatsapp.net",
                "g.whatsapp.net",
                "amazonaws.com",
                "s3.amazonaws.com",
                "bucket.s3.amazonaws.com",
                "d111111abcdef8.cloudfront.net",
                "x.blob.core.windows.net",
                "github.com",
                "raw.githubusercontent.com",
                "discord.gg",
                "dropbox.com",
                "signal.org",
                "a248.e.akamai.net",
                "www.gov.uk",
            )
        val links = hosts.map { link("https://$it/x", RiskLevel.SAFE) }
        assertEquals(emptyList<String>(), MessageLinks.toBlock(links, shorteners))
    }

    @Test
    fun `only the risky links when the message has some`() {
        val links = listOf(link("https://evil.xyz/pay"), link("https://real-shop.gr/offers", RiskLevel.SAFE))
        assertEquals(listOf("evil.xyz"), MessageLinks.toBlock(links, shorteners))
    }

    @Test
    fun `safe links count only in messages from listed messaging apps`() {
        val safe = listOf(link("https://qwzkt.info/Ab12", RiskLevel.SAFE))
        assertEquals(listOf("qwzkt.info"), MessageLinks.toBlock(safe, shorteners))
        assertEquals(emptyList<String>(), MessageLinks.toBlock(safe, shorteners, listedApp = false))
        assertEquals(
            listOf("evil.xyz"),
            MessageLinks.toBlock(listOf(link("https://evil.xyz/1")), shorteners, listedApp = false),
        )
    }

    @Test
    fun `blocks one site on a hosting service, not the service`() {
        assertEquals(
            listOf("prize-gr.github.io", "eshop-fake.com.gr"),
            MessageLinks.toBlock(
                listOf(link("https://prize-gr.github.io/win"), link("https://eshop-fake.com.gr/pay")),
                shorteners,
            ),
        )
    }
}
