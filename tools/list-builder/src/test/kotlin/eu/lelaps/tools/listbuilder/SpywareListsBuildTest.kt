package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.AppKeys
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.ListKind
import eu.lelaps.core.lists.asDomainSet
import eu.lelaps.core.rules.EnvelopeSigner
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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

class SpywareListsBuildTest {
    @get:Rule val tmp = TemporaryFolder()

    private val cert256 = "ab".repeat(32)
    private val cert1 = "cd".repeat(20)

    @After
    fun reset() {
        BuildListsCommand.mvtRawBase = "https://raw.githubusercontent.com"
        BuildListsCommand.allowBigChange = false
        BuildListsCommand.heldFile = null
    }

    @Test
    fun `stix2 keeps server names, app names and certificates only`() {
        val domains = Stix2.parse(paid(), Stix2.Take.DOMAINS)
        assertEquals(
            setOf("c2.spy.test", "a.spy.test", "b.spy.test", "sub.microsoft.com", "evil-spy.test"),
            domains.entries,
        )
        assertEquals(1, domains.skipped) // the IP address
        val apps = Stix2.parse(paid(), Stix2.Take.APPS)
        assertEquals(
            setOf("pkg:com.spy.agent", "pkg:com.google.android.gms", "cert256:$cert256"),
            apps.entries,
        )
    }

    @Test
    fun `stix2 that is not a bundle gives nothing`() {
        assertTrue(Stix2.parse("[]", Stix2.Take.DOMAINS).entries.isEmpty())
        assertTrue(Stix2.parse("""{"objects":[{"type":"malware"}]}""", Stix2.Take.APPS).entries.isEmpty())
    }

    @Test
    fun `mvt index gives one file per GitHub item`() {
        val items = MvtIndex.parse(index(), "https://raw.example")
        assertEquals(
            listOf(
                MvtIndex.Item(
                    "NSO Group Pegasus Indicators of Compromise",
                    "https://raw.example/o/r/main/pegasus.stix2",
                ),
                MvtIndex.Item("Stalkerware Indicators of Compromise", "https://raw.example/o/r/master/stalker.stix2"),
                MvtIndex.Item("Some other list", null),
            ),
            items,
        )
    }

    @Test
    fun `mvt index refuses a path that climbs out`() {
        val yaml = index().replace("path: pegasus.stix2", "path: ../../x.stix2")
        assertNull(MvtIndex.parse(yaml).first().url)
    }

    @Test
    fun `builds the three spyware lists with their guards`() {
        val server = MockWebServer()
        server.start()
        BuildListsCommand.mvtRawBase = server.url("/").toString()
        server.enqueue(ok(index()))
        server.enqueue(ok(paid()))
        server.enqueue(ok(stalker()))
        val (config, key) = repo(server.url("/indicators.yaml").toString())
        val out = File(config.parentFile, "out")
        BuildListsCommand.allowBigChange = true // the first build of a guarded list is checked by a person
        withSigningKey(key) { assertEquals(0, BuildListsCommand.run(listOf(config.path, out.path))) }

        val servers = HashSetFile.open(File(out, "spyware.bin"))
        assertEquals(ListKind.SPYWARE, servers.kind)
        val serverSet = servers.asDomainSet()
        assertNotNull(serverSet.match("x.c2.spy.test"))
        assertNotNull(serverSet.match("b.spy.test"))
        assertNull(serverSet.match("sub.microsoft.com")) // under a never-block site
        assertNull(serverSet.match("stalk.test")) // stalkerware servers are not in this list
        assertEquals(4, servers.count)

        val apps = HashSetFile.open(File(out, "spyware-apps.bin"))
        assertEquals(ListKind.SPYWARE_APPS, apps.kind)
        val appSet = apps.asDomainSet()
        assertTrue(appSet.containsExact(AppKeys.pkg("com.spy.agent")!!))
        assertTrue(appSet.containsExact(AppKeys.cert256(cert256)!!))
        assertTrue(appSet.containsExact(AppKeys.pkg("com.own.spy")!!)) // own file
        assertFalse(appSet.containsExact(AppKeys.pkg("com.google.android.gms")!!)) // never flagged

        val stalkers = HashSetFile.open(File(out, "stalkerware-apps.bin")).asDomainSet()
        assertTrue(stalkers.containsExact(AppKeys.pkg("com.stalk.app")!!))
        assertTrue(stalkers.containsExact(AppKeys.cert1(cert1)!!))
        assertFalse(stalkers.containsExact(AppKeys.pkg("com.spy.agent")!!))
        assertEquals(3, server.requestCount) // the index once, each file once
        server.close()
    }

    @Test
    fun `a big jump in one day stops the build until a person allows it`() {
        val before = longArrayOf(1, 2, 3, 4)
        BuildListsCommand.checkChange("spyware.bin", before, longArrayOf(1, 2, 3, 4, 5, 6), maxAdded = 2)
        val grown =
            runCatching { BuildListsCommand.checkChange("spyware.bin", before, longArrayOf(1, 2, 3, 4, 5, 6, 7), 2) }
        assertTrue(grown.exceptionOrNull()?.message.orEmpty().contains("allow_big_change"))
        val shrunk = runCatching { BuildListsCommand.checkChange("spyware.bin", before, longArrayOf(1), 2) }
        assertTrue(shrunk.isFailure)
        BuildListsCommand.allowBigChange = true
        BuildListsCommand.checkChange("spyware.bin", before, longArrayOf(1), 2)
    }

    @Test
    fun `a shared host or a parent of a never-block site is never a whole-site entry`() {
        val kept =
            BuildListsCommand.shield(
                setOf("duckdns.org", "spy.duckdns.org", "com.gr", "alpha.gr", "c2.spy.test"),
                neverBlock = setOf("e-banking.alpha.gr"),
                sharedHosts = setOf("duckdns.org", "com.gr"),
            )
        assertEquals(setOf("spy.duckdns.org", "c2.spy.test"), kept)
    }

    @Test
    fun `many new certificates in one day stop a guarded app list`() {
        val certs = (1..3).map { AppKeys.cert256(it.toString(16).padStart(64, '0'))!! }.toSet()
        BuildListsCommand.checkCerts("spyware-apps.bin", LongArray(0), certs, maxAdded = 3)
        val more = certs + AppKeys.cert256("f".repeat(64))!!
        val failed = runCatching { BuildListsCommand.checkCerts("spyware-apps.bin", LongArray(0), more, maxAdded = 3) }
        assertTrue(failed.exceptionOrNull()?.message.orEmpty().contains("allow_big_change"))
        // Certificates already in the list do not count again.
        val old = HashSetFile.hashesOf(certs)
        BuildListsCommand.checkCerts("spyware-apps.bin", old, more, maxAdded = 1)
    }

    @Test
    fun `a guarded list that fails keeps yesterday's copy and is reported`() {
        val server = MockWebServer()
        server.start()
        BuildListsCommand.mvtRawBase = server.url("/").toString()
        repeat(2) {
            server.enqueue(ok(index()))
            server.enqueue(ok(paid()))
            server.enqueue(ok(stalker()))
        }
        val (config, key) = repo(server.url("/indicators.yaml").toString())
        val day1 = File(config.parentFile, "day1")
        BuildListsCommand.allowBigChange = true
        withSigningKey(key) { assertEquals(0, BuildListsCommand.run(listOf(config.path, day1.path))) }
        val yesterday = File(day1, "spyware.bin").readBytes()

        // Day 2: the source suddenly has far fewer servers (shrunk by more than half).
        BuildListsCommand.allowBigChange = false
        server.close()
        val broken = MockWebServer()
        broken.start()
        BuildListsCommand.mvtRawBase = broken.url("/").toString()
        broken.enqueue(ok(index()))
        broken.enqueue(ok(bundle("[domain-name:value = 'c2.spy.test']", "[app:id = 'com.spy.agent']")))
        broken.enqueue(ok(stalker()))
        val (config2, _) = repo(broken.url("/indicators.yaml").toString(), "repo2")
        val held = File(tmp.root, "held.txt")
        BuildListsCommand.heldFile = held
        val day2 = File(config2.parentFile, "day2")
        withSigningKey(key) { assertEquals(0, BuildListsCommand.run(listOf(config2.path, day2.path, day1.path))) }

        assertTrue(File(day2, "spyware.bin").readBytes().contentEquals(yesterday))
        assertTrue(held.readText().contains("spyware.bin"))
        broken.close()
    }

    @Test
    fun `a guarded list with no copy from yesterday waits for a person`() {
        val server = MockWebServer()
        server.start()
        BuildListsCommand.mvtRawBase = server.url("/").toString()
        server.enqueue(ok(index()))
        server.enqueue(ok(paid()))
        server.enqueue(ok(stalker()))
        val (config, key) = repo(server.url("/indicators.yaml").toString())
        val held = File(tmp.root, "held.txt")
        BuildListsCommand.heldFile = held
        val out = File(config.parentFile, "out")
        withSigningKey(key) {
            assertEquals(0, BuildListsCommand.run(listOf(config.path, out.path, tmp.newFolder("none").path)))
        }
        assertFalse(File(out, "spyware.bin").exists())
        assertTrue(held.readText().contains("spyware.bin"))
        server.close()
    }

    private fun repo(
        indexUrl: String,
        name: String = "repo",
    ): Pair<File, File> {
        val root = tmp.newFolder(name)
        File(root, "settings.gradle.kts").writeText("")
        File(root, "own-spyware-apps.txt").writeText("# own entries\npkg:com.own.spy\nnot a key\n")
        val config =
            File(root, "lists.json").apply {
                writeText(
                    """
                    {"outputs":[
                      {"file":"spyware.bin","kind":"SPYWARE","sources":["mvt:$indexUrl"],"exclude":["Stalkerware"],
                       "dropUnderNeverBlock":true,"maxDailyAdded":500},
                      {"file":"spyware-apps.bin","kind":"SPYWARE_APPS","take":"apps",
                       "sources":["mvt:$indexUrl","file:own-spyware-apps.txt"],"exclude":["Stalkerware"]},
                      {"file":"stalkerware-apps.bin","kind":"STALKERWARE_APPS","take":"apps",
                       "sources":["mvt:$indexUrl"],"include":["Stalkerware"]}
                    ],
                     "neverBlock":["microsoft.com"],
                     "neverFlagApps":["com.google.android.gms"]}
                    """.trimIndent(),
                )
            }
        val key =
            File(root, "k").apply {
                writeText(Base64.getEncoder().encodeToString(EnvelopeSigner.generateKeyPair().first))
            }
        return config to key
    }

    private fun ok(body: String) = MockResponse.Builder().body(body).build()

    private fun index() =
        """
        indicators:
          -
            type: github
            name: NSO Group Pegasus Indicators of Compromise
            sources:
              - Amnesty International
            references:
              - https://www.amnesty.org/en/latest/research/
            github:
              owner: o
              repo: r
              branch: main
              path: pegasus.stix2

          -
            type: github
            name: Stalkerware Indicators of Compromise
            github:
              owner: o
              repo: r
              branch: master
              path: stalker.stix2

          -
            type: download
            name: Some other list
            download_url: https://example.test/list.stix2
        """.trimIndent()

    private fun paid() =
        bundle(
            "[domain-name:value = 'c2.spy.test']",
            "[domain-name:value = 'a.spy.test'] OR [domain-name:value = 'b.spy.test']",
            "[domain-name:value = '1.2.3.4']",
            "[domain-name:value = 'sub.microsoft.com']",
            "[domain-name:value = 'Evil-Spy.test.']",
            "[app:id = 'com.spy.agent']",
            "[app:id = 'com.google.android.gms']",
            "[app:cert.sha256 = '${cert256.uppercase()}']",
            "[file:hashes.sha256 = '${"ef".repeat(32)}']",
            "[email-addr:value = 'someone@spy.test']",
        )

    private fun stalker() =
        bundle(
            "[app:id = 'com.stalk.app']",
            "[app:cert.sha1 = '$cert1']",
            "[domain-name:value = 'stalk.test']",
        )

    private fun bundle(vararg patterns: String): String =
        patterns.joinToString(",", """{"type":"bundle","objects":[{"type":"malware","name":"x"},""", "]}") {
            """{"type":"indicator","pattern_type":"stix","pattern":"${it.replace("'", "\\u0027")}"}"""
        }

    private fun withSigningKey(
        key: File,
        block: () -> Unit,
    ) {
        System.setProperty("lelaps.signing.key.file", key.path)
        System.setProperty("lelaps.signing.key.id", "test")
        try {
            block()
        } finally {
            System.clearProperty("lelaps.signing.key.file")
            System.clearProperty("lelaps.signing.key.id")
        }
    }
}
