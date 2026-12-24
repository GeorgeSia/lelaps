package eu.lelaps.core.lists

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class ListsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `normalize cleans and rejects bad names`() {
        assertEquals("example.com", Domains.normalize(" Example.COM. "))
        assertEquals("example.com", Domains.normalize("*.example.com"))
        assertEquals("xn--bcher-kva.de", Domains.normalize("bücher.de"))
        assertNull(Domains.normalize("localhost"))
        assertNull(Domains.normalize("192.168.1.1"))
        assertNull(Domains.normalize("bad_domain-.com"))
        assertNull(Domains.normalize(""))
    }

    @Test
    fun `parents stop before tld`() {
        assertEquals(listOf("a.b.evil.com", "b.evil.com", "evil.com"), Domains.withParents("a.b.evil.com"))
        assertEquals(listOf("evil.com"), Domains.withParents("evil.com"))
    }

    @Test
    fun `parser reads hosts adblock and plain formats`() {
        val text =
            """
            # comment
            ! adblock comment
            0.0.0.0 hosts.example
            127.0.0.1 hosts2.example # trailing
            ||adblock.example^
            ||withpath.example^${'$'}third-party
            plain.example
            *.wild.example
            @@||allowed.example^
            not a domain
            """.trimIndent()
        val p = ListParser.parse(text)
        assertEquals(
            setOf("hosts.example", "hosts2.example", "adblock.example", "plain.example", "wild.example"),
            p.blocked,
        )
        assertEquals(setOf("allowed.example"), p.allowed)
        assertEquals(2, p.skipped)
    }

    @Test
    fun `hash set file round trip with parent match`() {
        val hashes = HashSetFile.hashesOf(listOf("evil.com", "phish.example", "evil.com"))
        val out = ByteArrayOutputStream()
        HashSetFile.write(out, ListKind.THREATS, 7, hashes)
        val file = HashSetFile.parse(out.toByteArray())
        assertEquals(2, file.count)
        assertEquals(7L, file.version)
        val set = file.asDomainSet()
        assertEquals("evil.com", set.match("login.evil.com"))
        assertNull(set.match("notevil.com"))
    }

    @Test
    fun `memory mapped lookup of 1_5M domains is under 1 ms`() {
        val rnd = Random(42)
        val domains = (0 until 1_500_000).map { "d$it-${rnd.nextInt()}.example" }
        val f = tmp.newFile("big.bin")
        HashSetFile.write(f, ListKind.THREATS, 1, HashSetFile.hashesOf(domains))
        val set = HashSetFile.open(f).asDomainSet()
        val queries = (0 until 2_000).map { if (it % 2 == 0) "x.${domains[it * 7]}" else "miss$it.example.org" }
        queries.take(200).forEach { set.match(it) } // warm up
        val start = System.nanoTime()
        var hits = 0
        queries.forEach { if (set.match(it) != null) hits++ }
        val perLookupMs = (System.nanoTime() - start) / 1e6 / queries.size
        assertEquals(1_000, hits)
        assertTrue("lookup took $perLookupMs ms", perLookupMs < 1.0)
    }

    @Test
    fun `bloom filter has no false negatives and few false positives`() {
        val domains = (0 until 50_000).map { "nrd$it.example" }
        val f = tmp.newFile("nrd.bloom")
        BloomFile.build(domains, 0.01, 3, f)
        val bloom = BloomFile.open(f)
        assertTrue(domains.all { bloom.mightContain(it) })
        val fp = (0 until 20_000).count { bloom.mightContain("other$it.example") }
        assertTrue("false positives $fp", fp < 400)
        assertEquals(3L, bloom.version)
    }

    @Test
    fun `bloom filter never matches a known site and loses almost no entry`() {
        val domains = (0 until 50_000).map { "nrd$it.example" }.toSet()
        val known = (0 until 20_000).map { "shop$it.example" }
        val f = tmp.newFile("nrd-known.bloom")
        val plain = tmp.newFile("nrd-plain.bloom")
        assertEquals(0, BloomFile.build(domains, 0.01, 3, plain))
        assertTrue("the test needs wrong matches", known.any { BloomFile.open(plain).mightContain(it) })

        val lost = BloomFile.build(domains, 0.01, 3, f, known)
        val bloom = BloomFile.open(f)
        assertEquals(emptyList<String>(), known.filter { bloom.mightContain(it) })
        assertEquals(lost, domains.count { !bloom.mightContain(it) })
        assertTrue("lost $lost", lost < 500)
        assertEquals(plain.length(), f.length())
    }

    @Test
    fun `a known site that really is on the list stays on it`() {
        val f = tmp.newFile("nrd-both.bloom")
        val domains = (0 until 1_000).map { "nrd$it.example" }.toSet()
        BloomFile.build(domains, 0.01, 3, f, listOf("nrd7.example"))
        assertTrue(BloomFile.open(f).mightContain("nrd7.example"))
    }

    @Test
    fun `diff applies to base`() {
        val base = longArrayOf(1, 3, 5, 7)
        val target = longArrayOf(2, 3, 7, 9)
        val diff = ListDiff.between(ListKind.THREATS, 1, base, 2, target)
        assertArrayEquals(longArrayOf(2, 9), diff.added)
        assertArrayEquals(longArrayOf(1, 5), diff.removed)
        assertArrayEquals(target, ListDiff.decode(diff.encode()).applyTo(base))
    }

    @Test
    fun `allow list wins and categories have priority`() {
        val matcher =
            DomainMatcher(
                threats = DomainSet.of(setOf("evil.com", "both.com")),
                trackers = DomainSet.of(setOf("track.com", "both.com")),
                ownAllowed = DomainSet.of(setOf("ok.evil.com")),
                ownBlocked = DomainSet.of(setOf("mine.org")),
            )
        assertEquals(BlockCategory.THREAT, matcher.match("x.evil.com")?.category)
        assertNull(matcher.match("ok.evil.com"))
        assertEquals(BlockCategory.THREAT, matcher.match("both.com")?.category)
        assertEquals(BlockCategory.TRACKER, matcher.match("api.track.com")?.category)
        assertEquals(BlockCategory.OWN_BLOCK, matcher.match("mine.org")?.category)
        assertFalse(
            DomainMatcher(trackers = DomainSet.of(setOf("t.com")), blockTrackers = false).match("t.com") != null,
        )
    }

    @Test
    fun `odd sub-names of a blocked site are blocked too`() {
        // Security check M2: names that are not valid host names were sent on as if nothing was listed.
        val matcher =
            DomainMatcher(
                threats = DomainSet.of(setOf("evil.com")),
                trackers = DomainSet.of(setOf("appsflyer.com")),
                spyware = DomainSet.of(setOf("spy.net")),
                ownAllowed = DomainSet.of(setOf("ok.evil.com")),
            )
        listOf(
            "-x.appsflyer.com",
            "x-.appsflyer.com",
            "a!b.appsflyer.com",
            "a~.APPSFLYER.com.",
            "${"x".repeat(64)}.appsflyer.com",
        )
            .forEach { assertEquals(it, BlockCategory.TRACKER, matcher.match(it)?.category) }
        assertEquals(BlockCategory.THREAT, matcher.match("a b.x.-y.evil.com")?.category)
        assertEquals(BlockCategory.SPYWARE, matcher.match("-.spy.net")?.category)
        assertTrue(matcher.isTracker("-x.appsflyer.com"))
        // The allow list still wins, and a name that is odd at its end belongs to no listed site.
        assertNull(matcher.match("-x.ok.evil.com"))
        assertNull(matcher.match("evil.com-"))
        assertNull(matcher.match("-"))
    }

    @Test
    fun `sites from dangerous messages are held, the allow list still wins`() {
        val matcher =
            DomainMatcher(
                threats = DomainSet.of(setOf("evil.com")),
                held = DomainSet.of(setOf("evil.com", "prize.info", "ok.info")),
                ownAllowed = DomainSet.of(setOf("ok.info")),
            )
        assertEquals(BlockCategory.HELD, matcher.match("www.prize.info")?.category)
        assertEquals(BlockCategory.THREAT, matcher.match("evil.com")?.category)
        assertNull(matcher.match("ok.info"))
    }
}
