package eu.lelaps.core.link

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.rules.PackCodec
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Security check M1: a link is read the way a browser opens it, whatever is hidden in it. */
class DisguisedLinksTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val global = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
    private val checker =
        LinkChecker({ LinkContext(threats = DomainSet.of(setOf("known-scam.example")), brands = global.brands) })

    private fun one(text: String): FoundUrl = UrlExtractor.extract(text).single()

    @Test
    fun `characters nobody sees cannot hide the real site`() =
        runTest {
            // Soft hyphen, zero-width space, word joiner: the text shows "paypal.com", the browser opens another site.
            listOf(
                "Δείτε https://paypal.com\u00AD.evil.example/login" to "paypal.com.evil.example",
                "Δείτε paypal.com\u200B.evil.top/login" to "paypal.com.evil.top",
                "https://paypal.com\u2060.evil.example" to "paypal.com.evil.example",
            ).forEach { (text, site) ->
                val r = checker.check(one(text))
                assertEquals(site, r.url.host)
                assertTrue(r.url.disguised)
                assertEquals(RiskLevel.DANGER, r.verdict.level)
                assertTrue(ReasonCode.LINK_HIDDEN_ADDRESS in r.verdict.reasons)
            }
            val listed = checker.check(one("Πληρώστε: https://known-scam.ex\u00ADample/pay"))
            assertEquals("known-scam.example", listed.url.host)
            assertTrue(ReasonCode.LINK_ON_BLOCKLIST in listed.verdict.reasons)
        }

    @Test
    fun `other dots and escapes are read like a browser`() =
        runTest {
            listOf(
                "https://known-scam\uFF0Eexample/x",
                "https://known-scam\u3002example/x",
                "https://known-scam%2Eexample/x",
                "https://KNOWN-SCAM.EXAMPLE./x",
            ).forEach { text ->
                val r = checker.check(one(text))
                assertEquals(text, "known-scam.example", r.url.host)
                assertEquals(text, RiskLevel.DANGER, r.verdict.level)
            }
            assertTrue(one("https://known-scam%2Eexample/x").disguised)
            // A Chinese full stop after a link is not a trick by itself.
            assertFalse(one("https://example.com\u3002").disguised)
        }

    @Test
    fun `number forms of an IP address are found`() =
        runTest {
            mapOf(
                "http://3232235777/login" to "192.168.1.1",
                "http://0x7f000001/" to "127.0.0.1",
                "http://0300.0250.1.1/" to "192.168.1.1",
                "http://127.1/" to "127.0.0.1",
            ).forEach { (text, ip) ->
                val u = one(text)
                assertEquals(text, ip, u.host)
                assertTrue(text, u.isIp && u.disguised)
            }
            val v6 = one("http://[::1]/admin")
            assertEquals("[::1]", v6.host)
            assertTrue(v6.isIp)
            val r = checker.check(one("http://3232235777/login"))
            assertEquals(RiskLevel.DANGER, r.verdict.level)
            assertTrue(ReasonCode.LINK_IP_ADDRESS in r.verdict.reasons)
            assertFalse(one("http://192.168.1.1/x").disguised)
        }

    @Test
    fun `site names that browsers open are found`() {
        val text = "https://-x.example.com/a https://x-.example.com/b https://a_b.example.com/c a_b.example.com/d"
        val hosts = UrlExtractor.extract(text).map { it.host }
        assertEquals(listOf("-x.example.com", "x-.example.com", "a_b.example.com", "a_b.example.com"), hosts)
    }

    @Test
    fun `a backslash ends the site like in a browser`() {
        val u = one("Δες https://evil.example\\@paypal.com/ τώρα")
        assertEquals("evil.example", u.host)
        assertFalse(u.hasUserInfo)
        assertTrue(u.disguised)
    }

    @Test(timeout = 10_000)
    fun `a very long run of dots is read quickly and without a crash`() {
        // Security check L5: "a.a.a…" overflowed the stack of the link pattern on a computer.
        assertTrue(UrlExtractor.extract("a.".repeat(300_000)).isEmpty())
        assertEquals("evil.top", one("x ".repeat(100_000) + "https://evil.top/pay").host)
    }

    @Test
    fun `hidden marks around a link change nothing`() {
        val around = one("\u200Ewww.example.com\u200E")
        assertEquals("www.example.com", around.host)
        assertFalse(around.disguised)
        val after = one("Δες https://www.eurobank.gr/el\u200B σήμερα")
        assertEquals("www.eurobank.gr", after.host)
        assertFalse(after.disguised)
        // A no-break space ends a link, as on Android.
        assertEquals("/el", one("Δες https://www.eurobank.gr/el\u00A0σήμερα").path)
        assertEquals("www.eurobank.gr", one("Δες https://www.eurobank.gr\u00A0σήμερα").host)
    }
}
