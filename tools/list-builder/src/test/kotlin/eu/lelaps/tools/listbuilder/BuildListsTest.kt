package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.asDomainSet
import eu.lelaps.core.rules.EnvelopeSigner
import eu.lelaps.core.rules.EnvelopeVerifier
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class BuildListsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `builds lists, diff and signed manifest`() {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse.Builder().body("0.0.0.0 evil.example\n||phish.example^\ngoogle.com\n").build())
        server.enqueue(MockResponse.Builder().body("evil.example\nnew.example\n").build())
        val root = tmp.newFolder("repo")
        File(root, "settings.gradle.kts").writeText("")
        File(root, "own.txt").writeText("mine.example\n")
        val config =
            File(root, "lists.json").apply {
                writeText(
                    """
                    {"outputs":[{"file":"threats.bin","kind":"THREATS","sources":["${server.url(
                        "/a",
                    )}","file:own.txt"]}],
                     "neverBlock":["google.com"]}
                    """.trimIndent(),
                )
            }
        val (priv, pub) = EnvelopeSigner.generateKeyPair()
        val keyFile = File(root, "k").apply { writeText(Base64.getEncoder().encodeToString(priv)) }
        val out1 = File(root, "out1")
        withSigningKey(keyFile) { assertEquals(0, BuildListsCommand.run(listOf(config.path, out1.path))) }

        val set = HashSetFile.open(File(out1, "threats.bin")).asDomainSet()
        assertNotNull(set.match("login.evil.example"))
        assertNotNull(set.match("mine.example"))
        assertNull(set.match("google.com"))

        // Second build with a changed source creates a diff (same hour -> same version is fine for the test).
        config.writeText(config.readText().replace("/a", "/b"))
        val out2 = File(root, "out2")
        withSigningKey(keyFile) { assertEquals(0, BuildListsCommand.run(listOf(config.path, out2.path, out1.path))) }
        val payload = EnvelopeVerifier(mapOf("test" to pub)).verify(File(out2, "manifest.pack").readBytes())
        assertTrue(payload.isSuccess)
        val manifest = Json.decodeFromString(Manifest.serializer(), payload.getOrNull()!!.decodeToString())
        val entry = manifest.files.single()
        assertEquals(BuildListsCommand.sha256(File(out2, "threats.bin")), entry.sha256)
        assertEquals(1, entry.diffs.size)
        server.close()
    }

    @Test
    fun `a file output is copied as it is into the signed manifest`() {
        val root = tmp.newFolder("repo2")
        File(root, "settings.gradle.kts").writeText("")
        val model = File(root, "model.bin").apply { writeBytes(ByteArray(300) { it.toByte() }) }
        val config =
            File(root, "lists.json").apply {
                writeText(
                    """{"outputs":[{"file":"text-model.bin","kind":"TEXT_MODEL","format":"file","sources":["file:model.bin"]}]}""",
                )
            }
        val (priv, pub) = EnvelopeSigner.generateKeyPair()
        val keyFile = File(root, "k").apply { writeText(Base64.getEncoder().encodeToString(priv)) }
        val out = File(root, "out")
        withSigningKey(keyFile) { assertEquals(0, BuildListsCommand.run(listOf(config.path, out.path))) }
        assertTrue(model.readBytes().contentEquals(File(out, "text-model.bin").readBytes()))
        val payload = EnvelopeVerifier(mapOf("test" to pub)).verify(File(out, "manifest.pack").readBytes())
        val entry = Json.decodeFromString(Manifest.serializer(), payload.getOrNull()!!.decodeToString()).files.single()
        assertEquals("file", entry.format)
        assertEquals(BuildListsCommand.sha256(model), entry.sha256)
    }

    init {
        BuildListsCommand.retryWaitMs = 0
    }

    @Test
    fun `a source that fails for a moment is downloaded again`() {
        // Daily data 2026-12-15: one short server outage stopped the whole build.
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse.Builder().code(503).build())
        server.enqueue(MockResponse.Builder().code(429).build())
        server.enqueue(MockResponse.Builder().body("evil.example\n").build())
        val (config, keyFile) = oneSourceRepo(server.url("/a").toString())
        val out = File(config.parentFile, "out")
        withSigningKey(keyFile) { assertEquals(0, BuildListsCommand.run(listOf(config.path, out.path))) }
        assertNotNull(HashSetFile.open(File(out, "threats.bin")).asDomainSet().match("evil.example"))
        assertEquals(3, server.requestCount)
        server.close()
    }

    @Test
    fun `a source that keeps failing still stops the build`() {
        val server = MockWebServer()
        server.start()
        repeat(BuildListsCommand.FETCH_TRIES) { server.enqueue(MockResponse.Builder().code(503).build()) }
        val (config, keyFile) = oneSourceRepo(server.url("/a").toString())
        val failure =
            runCatching {
                withSigningKey(keyFile) { BuildListsCommand.run(listOf(config.path, "${config.parent}/out")) }
            }
        assertTrue(failure.exceptionOrNull()?.message.orEmpty().contains("HTTP 503"))
        assertEquals(BuildListsCommand.FETCH_TRIES, server.requestCount)
        server.close()
    }

    @Test
    fun `a missing source is not asked again`() {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse.Builder().code(404).build())
        val (config, keyFile) = oneSourceRepo(server.url("/a").toString())
        val failure =
            runCatching {
                withSigningKey(keyFile) { BuildListsCommand.run(listOf(config.path, "${config.parent}/out")) }
            }
        assertTrue(failure.exceptionOrNull()?.message.orEmpty().contains("HTTP 404"))
        assertEquals(1, server.requestCount)
        server.close()
    }

    private fun oneSourceRepo(url: String): Pair<File, File> {
        val root = tmp.newFolder()
        File(root, "settings.gradle.kts").writeText("")
        val config =
            File(root, "lists.json").apply {
                writeText("""{"outputs":[{"file":"threats.bin","kind":"THREATS","sources":["$url"]}]}""")
            }
        val keyFile =
            File(root, "k").apply {
                writeText(Base64.getEncoder().encodeToString(EnvelopeSigner.generateKeyPair().first))
            }
        return config to keyFile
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
