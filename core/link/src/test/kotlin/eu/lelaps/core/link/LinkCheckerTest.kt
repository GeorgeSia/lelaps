package eu.lelaps.core.link

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.test.runTest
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
            "https://www.whatsapp.com/download",
            "https://static.whatsapp.net/rsrc.php/x.png",
            "https://wa.me/306900000000",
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
    fun `Greek abbreviations are not links`() {
        listOf(
            "Αρ. Γ.Ε.ΜΗ. 006419801000",
            "Public Retail A.E. και Ο.Τ.Ε.Π.Α.",
            "π.χ. αύριο, κ.λπ.",
            "Ν.Π.Δ.Δ. και Α.Φ.Μ. 123456789",
            "Ε.Λ.Τ.Α. Courier",
        ).forEach { assertTrue(it, UrlExtractor.extract(it).isEmpty()) }
    }

    @Test
    fun `a link to an app file is a sign`() =
        runTest {
            val r =
                LinkChecker({
                    LinkContext()
                }).checkText("klik hier: https://mijn.example-mobiel.com/nieuw.apk").single()
            assertTrue(ReasonCode.LINK_APP_FILE in r.verdict.reasons)
            assertEquals(RiskLevel.CAUTION, r.verdict.level)
        }

    @Test
    fun `plain IP address in text is not a link, with http or a path it is`() {
        // Website security alert (2026-11-13): "Wordfence has blocked IP address 34.106.191.72."
        assertTrue(
            UrlExtractor.extract("Wordfence has blocked IP address 34.106.191.72. User IP: 34.106.191.72").isEmpty(),
        )
        assertEquals(1, UrlExtractor.extract("Pay here: 185.23.4.5/pay").size)
        assertEquals(1, UrlExtractor.extract("Pay here: http://185.23.4.5").size)
    }

    @Test
    fun `marketing email footer of a Greek shop has no link`() {
        // Real Public newsletter preview (2026-11-13) that gave a false "do not tap the link".
        val email =
            "👀 Ψψιτ, εσύ! Οι Black Friday προσφορές σε φωνάζουν!\n📢 Μόνο 279€ Dyson " +
                "V8 Cyclone σκούπα! Εδώ οι προσφορές τα λένε όλα! \nΑν βλέπεις περίεργα " +
                "το email, πάτησε εδώ.\nΑυτό το μήνυμα εστάλη από την εταιρεία Public " +
                "Retail A.E. (Αρ. Γ.Ε.ΜΗ. 006419801000). Eάν επιθυμείτε να μην " +
                "λαμβάνετε ενημερώσεις προωθητικού περιεχομένου από την Public Retail " +
                "A.E. μπορείτε να διαγραφείτε εδώ."
        assertTrue(UrlExtractor.extract(email).isEmpty())
    }

    @Test
    fun `addresses with real Greek and EU endings are still found`() {
        val hosts = UrlExtractor.extract("Δείτε το δοκιμή.ελ ή το παράδειγμα.ευ σήμερα").map { it.displayHost }
        assertEquals(listOf("δοκιμή.ελ", "παράδειγμα.ευ"), hosts)
        // With http it is always a link, whatever the ending.
        assertEquals(1, UrlExtractor.extract("https://γ.ε.μη/login").size)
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
    fun `expander does not contact private addresses`() =
        runTest {
            val e = HttpShortLinkExpander(OkHttpClient())
            assertNull(e.expand("http://127.0.0.1:9/abc"))
            assertNull(e.expand("https://192.168.1.1/x"))
        }

    @Test
    fun `short link expanded to scam site is danger`() =
        runTest {
            val c = LinkChecker({ ctx }, { "https://known-scam.example/pay" })
            val r = c.check(UrlExtractor.parse("https://bit.ly/3xYz12")!!)
            assertEquals(RiskLevel.DANGER, r.verdict.level)
            assertTrue(ReasonCode.LINK_SHORTENED_TO_RISKY in r.verdict.reasons)
            assertEquals("known-scam.example", r.expandedTo?.host)
        }

    @Test
    fun `copies of Greek news sites are flagged and the real ones are fine`() =
        runTest {
            assertEquals(RiskLevel.SAFE, level("https://www.kathimerini.gr/politics/562/article"))
            assertEquals(RiskLevel.SAFE, level("https://www.protothema.gr/greece/article/1"))
            assertEquals(RiskLevel.SAFE, level("https://www.ertnews.gr/eidiseis/x"))
            // One letter changed, a look-alike digit, or the name on another site.
            assertEquals(RiskLevel.DANGER, level("https://kathimerlni.gr/article/1"))
            assertEquals(RiskLevel.DANGER, level("https://pr0tothema.gr/a"))
            assertTrue(level("https://protothema-news.com/a") != RiskLevel.SAFE)
            // Foreign news sites with similar short names stay safe.
            assertEquals(RiskLevel.SAFE, level("https://edition.cnn.com/world"))
            assertEquals(RiskLevel.SAFE, level("https://www.news24.com/news24/x"))
        }
}
