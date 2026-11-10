package eu.lelaps.core.link

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LinkCheckerTest {
    private val root =
        generateSequence(File("").absoluteFile) {
            it.parentFile
        }.first { File(it, "settings.gradle.kts").exists() }
    private val region = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val ctx =
        LinkContext(
            threats = DomainSet.of(setOf("known-scam.example")),
            newDomains = DomainSet.of(setOf("fresh-domain.com")),
            shorteners = DomainSet.of(global.shortenerDomains.toSet()),
            brands = region.brands + global.brands,
            riskyTlds = global.riskyTlds.toSet(),
        )
    private val checker = LinkChecker({ ctx })

    private suspend fun level(url: String): RiskLevel = checker.check(UrlExtractor.parse(url)!!).verdict.level

    private val good =
        listOf(
            "https://www.eurobank.gr/el/idiotes",
            "nbg.gr",
            "https://ibank.nbg.gr/web/",
            "https://www.gov.gr/ipiresies",
            "https://myaade.gov.gr/",
            "https://www.aade.gr/polites",
            "elta.gr/track",
            "https://www.elta-courier.gr",
            "https://www.google.com/search?q=lelaps",
            "https://www.youtube.com/watch?v=abc",
            "https://www.skroutz.gr/c/40/kinhta.html",
            "https://el.wikipedia.org/wiki/Λαίλαπα",
            "https://www.cosmote.gr/",
            "https://www.amazon.de/dp/B0",
            "https://www.paypal.com/gr/home",
            "https://www.vodafone.gr",
            "https://www.dei.gr/el/",
            "https://www.acscourier.net/el/",
            "https://www.alpha.gr/el/idiotes",
            "https://www.kathimerini.gr/society/",
            "https://www.booking.com/hotel/gr/x.html",
            "https://www.vinted.gr/",
            "https://revolut.com/el-GR",
            "https://www.ikea.gr",
            "https://www.public.gr",
            "https://www.plaisio.gr",
            "https://www.e-food.gr",
            "https://wolt.com/el/grc",
            "www.apple.com/iphone",
            "https://outlook.office.com/mail",
            "https://www.visa.com",
            "https://www.novartis.com",
            "https://vivaldi.com",
            "https://www.piraeusbank.gr/el",
            "https://www.speedex.gr",
            "https://boxnow.gr/el",
            "https://efka.gov.gr/el",
            "https://www.eydap.gr",
            "https://www.nova.gr/",
            "https://www.instagram.com/lelaps",
            "https://www.facebook.com/groups/x",
            "https://www.netflix.com/browse",
            "https://www.dhl.de/de/privatkunden.html",
            "https://www.ups.com/track",
            "https://www.microsoft.com/el-gr",
            "https://www.taxydromiki.com/track",
            "https://www.atticabank.gr",
            "https://www.vivawallet.com",
            "https://www.binance.com/en",
            "https://github.com/hagezi",
        )

    private val bad =
        listOf(
            "eurobsnk.gr" to RiskLevel.DANGER,
            "https://eurobank-secure-login.com/" to RiskLevel.DANGER,
            "elta-gr.top/track?id=5" to RiskLevel.DANGER,
            "https://elta.gr.delivery-update.xyz/pay" to RiskLevel.DANGER,
            "https://paypa1.com/signin" to RiskLevel.DANGER,
            "https://аpple.com/id" to RiskLevel.DANGER,
            "https://gοv.gr/epistrofi" to RiskLevel.DANGER,
            "http://192.168.4.5/login" to RiskLevel.DANGER,
            "https://aade-epistrofi.top" to RiskLevel.DANGER,
            "https://known-scam.example/x" to RiskLevel.DANGER,
            "https://sub.known-scam.example" to RiskLevel.DANGER,
            "https://piraeusbank-gr.com/verify" to RiskLevel.DANGER,
            "https://dhl-paket.de-track.cfd" to RiskLevel.DANGER,
            "https://acs-courier.support/p/1" to RiskLevel.DANGER,
            "https://amaz0n-account.com" to RiskLevel.DANGER,
            "https://netfllx.com/billing" to RiskLevel.DANGER,
            "https://googie.com" to RiskLevel.DANGER,
            "https://micros0ft-support.com" to RiskLevel.CAUTION,
            "bit.ly/3xYz12" to RiskLevel.CAUTION,
            "https://fresh-domain.com/" to RiskLevel.CAUTION,
            "https://cheap-shoes.top" to RiskLevel.CAUTION,
            "https://xn--80ak6aa92e.com" to RiskLevel.DANGER,
            "https://cosmote-bonus.click" to RiskLevel.DANGER,
            "https://dei-epistrofi.com/form" to RiskLevel.CAUTION,
            "https://speedex-gr.info/track" to RiskLevel.DANGER,
            "https://paypal.com@evil.xyz/login" to RiskLevel.DANGER,
            "www.eurobank.gr@secure-login.top" to RiskLevel.DANGER,
        )

    @Test
    fun `good links are safe`() =
        runTest {
            val wrong = good.filter { level(it) != RiskLevel.SAFE }
            assertEquals("false alarms: $wrong", emptyList<String>(), wrong)
        }

    @Test
    fun `bad links get at least the expected level`() =
        runTest {
            val missed =
                bad.filter { (url, min) ->
                    level(url).ordinal < min.ordinal
                }.map { "${it.first} -> ${level(it.first)}" }
            assertEquals("missed: $missed", emptyList<String>(), missed)
        }

    @Test
    fun `extracts links from greek sms`() {
        val sms = "Το δέμα σας κρατείται. Πληρώστε 1,99€ εδώ: elta-gr.top/p?id=8. Ευχαριστούμε! Email: info@elta.gr"
        val urls = UrlExtractor.extract(sms)
        assertEquals(listOf("elta-gr.top"), urls.map { it.host })
        assertEquals("/p?id=8", urls.single().path)
    }

    @Test
    fun `userinfo trick shows the real host`() {
        val u = UrlExtractor.extract("Δείτε εδώ https://paypal.com@evil.xyz/login τώρα").single()
        assertEquals("evil.xyz", u.host)
        assertTrue(u.hasUserInfo)
    }

    @Test
    fun `ignores non links`() {
        assertTrue(UrlExtractor.extract("e.g. file.txt version 1.2.3 at 3.5km").isEmpty())
        assertNull(UrlExtractor.parse("999.1.1.1"))
    }

    @Test
    fun `finds www and http links and unicode hosts`() {
        val hosts =
            UrlExtractor.extract("Δες www.example.com και http://test.gr/a, επίσης https://ελληνικά.gr").map {
                it.host
            }
        assertEquals(listOf("www.example.com", "test.gr", "xn--hxargifdar.gr"), hosts)
    }

    @Test
    fun `short link expanded to scam site is danger`() =
        runTest {
            val server = MockWebServer()
            server.enqueue(
                MockResponse.Builder().code(301).addHeader("Location", "https://known-scam.example/pay").build(),
            )
            server.start()
            val expander = HttpShortLinkExpander(OkHttpClient())
            val c = LinkChecker({ ctx.copy(shortenerNames = setOf("127.0.0.1")) }, expander)
            val r = c.check(UrlExtractor.parse("http://127.0.0.1:${server.port}/abc")!!)
            assertEquals(RiskLevel.DANGER, r.verdict.level)
            assertTrue(ReasonCode.LINK_SHORTENED_TO_RISKY in r.verdict.reasons)
            assertEquals("known-scam.example", r.expandedTo?.host)
            server.close()
        }
}
