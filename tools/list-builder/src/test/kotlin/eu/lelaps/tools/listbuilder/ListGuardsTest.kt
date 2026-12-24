package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.BloomFile
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.ListKind
import eu.lelaps.core.lists.asDomainSet
import eu.lelaps.core.rules.EnvelopeSigner
import eu.lelaps.core.rules.EnvelopeVerifier
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

/** Security check M7: every list is guarded against a poisoned or broken source, not only the spyware lists. */
class ListGuardsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val keys = EnvelopeSigner.generateKeyPair()

    /** A new-sites list that may add at most 20 names a day. */
    private val nrdConfig =
        """
        {"outputs":[{"file":"nrd.bloom","kind":"THREATS","format":"bloom","maxDailyAdded":20,
                     "sources":["file:nrd.txt"]}]}
        """

    @After
    fun reset() {
        BuildListsCommand.allowBigChange = false
        BuildListsCommand.heldFile = null
    }

    @Test
    fun `public suffixes, shared hosting and names above them are never whole entries`() {
        val wide =
            listOf(
                "com.gr",
                "gov.gr",
                "co.uk",
                "com.cy",
                "github.io",
                "blogspot.com",
                "herokuapp.com",
                "duckdns.org",
                "s3.amazonaws.com",
                "amazonaws.com", // above s3.amazonaws.com: every bucket is under it
                "core.windows.net",
            )
        wide.forEach { assertTrue(it, PublicSuffixes.covers(it)) }
        val sites = listOf("shop.com.gr", "bbc.co.uk", "phish.github.io", "bad.blogspot.com", "b.s3.amazonaws.com")
        (sites + "evil.example").forEach { assertFalse(it, PublicSuffixes.covers(it)) }
    }

    @Test
    fun `the public suffix file is read as clean names`() {
        assertEquals(setOf("co.uk", "com.gr"), PublicSuffixes.parse("// UK\nco.uk\n\nCOM.GR  // Greece\n"))
        assertTrue(runCatching { PublicSuffixes.parse("not a name!") }.isFailure)
        assertTrue(PublicSuffixes.names.size > 300)
    }

    @Test
    fun `every list drops public suffixes and shared hosts, not only the spyware lists`() {
        val feed =
            listOf(
                "com.gr",
                "co.uk",
                "github.io",
                "blogspot.com",
                "duckdns.org",
                "bank.example", // above a never-block site
                "evil.example",
                "phish.github.io",
                "bad.blogspot.com",
                "x.duckdns.org",
            )
        val repo =
            repo(
                "feed.txt" to feed.joinToString("\n"),
                config =
                    """
                    {"outputs":[
                      {"file":"threats.bin","kind":"THREATS","sources":["file:feed.txt"]},
                      {"file":"trackers.bin","kind":"TRACKERS","sources":["file:feed.txt"]},
                      {"file":"nrd.bloom","kind":"THREATS","format":"bloom","sources":["file:feed.txt"]}],
                     "neverBlock":["e-banking.bank.example","blogspot.com"],
                     "sharedHosts":["duckdns.org"]}
                    """,
            )
        val out = build(repo)
        for (file in listOf("threats.bin", "trackers.bin")) {
            val set = HashSetFile.open(File(out, file)).asDomainSet()
            // One entry for any of these would block every site under it on all phones.
            val blocked = listOf("shop.com.gr", "bbc.co.uk", "a.github.io", "news.blogspot.com", "home.duckdns.org")
            (blocked + "e-banking.bank.example").forEach { assertNull("$file $it", set.match(it)) }
            // Sites under them stay, also under a never-block site: only the spyware list drops those.
            val kept = listOf("evil.example", "phish.github.io", "bad.blogspot.com", "x.duckdns.org")
            kept.forEach { assertNotNull("$file $it", set.match(it)) }
        }
        assertEquals(4, BloomFile.parse(File(out, "nrd.bloom").readBytes()).count)
    }

    @Test
    fun `a whole host that phones already block stays, only a new one is dropped`() {
        // Hagezi lists some abused hosts whole (glitch.me, za.com), and phones blocked them before the guard.
        // Keeping those keeps today's blocking; a host that appears overnight (com.gr from a broken source) is
        // still dropped.
        val previous = tmp.newFolder("previous")
        val yesterday = setOf("glitch.me", "za.com", "duckdns.org", "bank.example", "evil.example")
        HashSetFile.write(File(previous, "threats.bin"), ListKind.THREATS, 2026122100, HashSetFile.hashesOf(yesterday))
        BloomFile.build(yesterday, 0.01, 2026122100, File(previous, "nrd.bloom"))
        val repo =
            repo(
                "feed.txt" to (yesterday + listOf("com.gr", "co.uk", "github.io")).joinToString("\n"),
                config =
                    """
                    {"outputs":[
                      {"file":"threats.bin","kind":"THREATS","sources":["file:feed.txt"]},
                      {"file":"nrd.bloom","kind":"THREATS","format":"bloom","sources":["file:feed.txt"]}],
                     "neverBlock":["e-banking.bank.example"],
                     "sharedHosts":["duckdns.org"]}
                    """,
            )
        val out = build(repo, previous = previous)

        val threats = HashSetFile.open(File(out, "threats.bin")).asDomainSet()
        listOf("app.glitch.me", "shop.za.com", "home.duckdns.org", "evil.example").forEach {
            assertNotNull(it, threats.match(it))
        }
        // New overnight, or above a site that must never be blocked: dropped, even when it was there yesterday.
        listOf("shop.com.gr", "bbc.co.uk", "a.github.io", "e-banking.bank.example").forEach {
            assertNull(it, threats.match(it))
        }
        // A Bloom filter cannot tell exactly what was there yesterday, so the new sites list never keeps one.
        assertEquals(1, BloomFile.parse(File(out, "nrd.bloom").readBytes()).count)
    }

    @Test
    fun `the short link list keeps short link services but never a public suffix`() {
        val repo =
            repo(
                "short.txt" to "bit.ly\nt.co\ncom.gr\ngithub.io\nevil.example\n",
                config =
                    """
                    {"outputs":[
                      {"file":"shorteners.bin","kind":"SHORTENERS","keepSharedHosts":true,"sources":["file:short.txt"]},
                      {"file":"threats.bin","kind":"THREATS","sources":["file:short.txt"]}],
                     "sharedHosts":["bit.ly","t.co"]}
                    """,
            )
        val out = build(repo)
        val shorteners = HashSetFile.open(File(out, "shorteners.bin")).asDomainSet()
        assertNotNull(shorteners.match("bit.ly"))
        assertNotNull(shorteners.match("t.co"))
        assertNull(shorteners.match("shop.com.gr"))
        assertNull(shorteners.match("someone.github.io"))
        // In the other lists a short link service is never a whole entry: it would block every short link.
        val threats = HashSetFile.open(File(out, "threats.bin"))
        assertNull(threats.asDomainSet().match("bit.ly"))
        assertEquals(1, threats.count)
    }

    @Test
    fun `a new sites list may not grow or shrink a lot in one day`() {
        val file = tmp.newFile("nrd.bloom")
        BloomFile.build(names(0 until 100), 0.01, 1, file)
        val before = BloomFile.parse(file.readBytes())
        BuildListsCommand.checkBloomChange("nrd.bloom", before, names(0 until 110), maxAdded = 20)
        val grown = runCatching { BuildListsCommand.checkBloomChange("nrd.bloom", before, names(0 until 150), 20) }
        assertTrue(grown.exceptionOrNull()?.message.orEmpty().contains("allow_big_change"))
        val shrunk = runCatching { BuildListsCommand.checkBloomChange("nrd.bloom", before, names(0 until 40), 20) }
        assertTrue(shrunk.isFailure)
        BuildListsCommand.allowBigChange = true
        BuildListsCommand.checkBloomChange("nrd.bloom", before, names(0 until 40), 20)
    }

    @Test
    fun `a new sites list that jumps in one day keeps yesterday's copy and is reported`() {
        val repo = repo("nrd.txt" to names(0 until 100).joinToString("\n"), config = nrdConfig)
        BuildListsCommand.allowBigChange = true // the first build of a guarded list is checked by a person
        val day1 = build(repo, "day1")
        BuildListsCommand.allowBigChange = false
        File(repo, "nrd.txt").writeText(names(0 until 150).joinToString("\n"))
        val held = File(tmp.root, "held.txt")
        BuildListsCommand.heldFile = held
        val day2 = build(repo, "day2", previous = day1)

        assertTrue(File(day2, "nrd.bloom").readBytes().contentEquals(File(day1, "nrd.bloom").readBytes()))
        assertEquals("nrd.bloom", held.readText())
        val entry = manifest(day2).files.single()
        assertEquals(100, entry.count)
        assertEquals(BuildListsCommand.sha256(File(day1, "nrd.bloom")), entry.sha256)
    }

    @Test
    fun `a new sites list within its daily limit is built`() {
        val repo = repo("nrd.txt" to names(0 until 100).joinToString("\n"), config = nrdConfig)
        BuildListsCommand.allowBigChange = true
        val day1 = build(repo, "day1")
        BuildListsCommand.allowBigChange = false
        File(repo, "nrd.txt").writeText(names(5 until 110).joinToString("\n")) // +10 -5
        val held = File(tmp.root, "held.txt")
        BuildListsCommand.heldFile = held
        val day2 = build(repo, "day2", previous = day1)

        assertEquals(105, BloomFile.parse(File(day2, "nrd.bloom").readBytes()).count)
        assertEquals("", held.readText())
    }

    @Test
    fun `known sites are never called new, a listed one still is`() {
        val shops = (0 until 5_000).map { "shop$it.example" }
        val csv = "GlobalRank,TldRank,Domain,TLD\n" + shops.mapIndexed { i, d -> "$i,$i,$d,example" }.joinToString("\n")
        val repo =
            repo(
                "nrd.txt" to (names(0 until 5_000) + "shop3.example").joinToString("\n"),
                "million.csv" to csv,
                "own.txt" to "# our own\nsmall-shop.example\nwww.other.example\n",
                config = knownConfig(minKnown = 5_000),
            )
        val bloom = BloomFile.parse(File(build(repo), "nrd.bloom").readBytes())
        val known = shops + listOf("small-shop.example", "other.example", "bank.example")
        assertEquals(listOf("shop3.example"), known.filter { bloom.mightContain(it) })
    }

    @Test
    fun `a broken list of known sites stops the new sites list`() {
        val repo =
            repo(
                "nrd.txt" to names(0 until 100).joinToString("\n"),
                "million.csv" to "<html>sorry</html>",
                "own.txt" to "small-shop.example",
                config = knownConfig(minKnown = 50),
            )
        val failure = runCatching { build(repo) }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty(), failure?.message.orEmpty().contains("known sites"))
    }

    private fun knownConfig(minKnown: Int) =
        """
        {"outputs":[{"file":"nrd.bloom","kind":"THREATS","format":"bloom","sources":["file:nrd.txt"],
                     "knownSites":["majestic:file:million.csv","file:own.txt"],"minKnownSites":$minKnown}],
         "neverBlock":["bank.example"]}
        """

    @Test
    fun `every list in lists json is guarded`() {
        val file =
            generateSequence(File("").absoluteFile) { it.parentFile }
                .map { File(it, "packs/lists.json") }
                .first { it.exists() }
        // Strict reading: a misspelled option would otherwise be ignored without a word.
        val config = Json.decodeFromString(ListsConfig.serializer(), file.readText())
        val lists = config.outputs.filter { it.format != "file" }
        assertEquals(emptyList<String>(), lists.filter { it.maxDailyAdded == null }.map { it.file })
        // A Bloom list can match a site by accident, so it is always checked against the known sites.
        val bloom = lists.filter { it.format == "bloom" }
        assertTrue(bloom.isNotEmpty() && bloom.all { it.minKnownSites >= 500_000 && it.falsePositiveRate <= 0.001 })
        // Only the short link list may keep shared hosts such as bit.ly as whole entries.
        assertEquals(listOf("shorteners.bin"), lists.filter { it.keepSharedHosts }.map { it.file })
        // No source follows a moving "latest" copy on a mirror: https only, from where the list is made.
        val remote = lists.flatMap { it.sources }.filterNot { it.startsWith("file:") }
        assertTrue(remote.toString(), remote.all { "https://" in it && "@latest" !in it })
    }

    private fun repo(
        vararg files: Pair<String, String>,
        config: String,
    ): File {
        val root = tmp.newFolder()
        File(root, "settings.gradle.kts").writeText("")
        files.forEach { (name, text) -> File(root, name).writeText(text) }
        File(root, "lists.json").writeText(config.trimIndent())
        return root
    }

    private fun build(
        repo: File,
        name: String = "out",
        previous: File? = null,
    ): File {
        val out = File(repo, name)
        val key = File(repo, "k").apply { writeText(Base64.getEncoder().encodeToString(keys.first)) }
        System.setProperty("lelaps.signing.key.file", key.path)
        System.setProperty("lelaps.signing.key.id", "test")
        try {
            val args = listOfNotNull(File(repo, "lists.json").path, out.path, previous?.path)
            assertEquals(0, BuildListsCommand.run(args))
        } finally {
            System.clearProperty("lelaps.signing.key.file")
            System.clearProperty("lelaps.signing.key.id")
        }
        return out
    }

    private fun manifest(out: File): Manifest {
        val payload = EnvelopeVerifier(mapOf("test" to keys.second)).verify(File(out, "manifest.pack").readBytes())
        return Json.decodeFromString(Manifest.serializer(), payload.getOrNull()!!.decodeToString())
    }

    private fun names(range: IntRange) = range.map { "site$it.example" }
}
