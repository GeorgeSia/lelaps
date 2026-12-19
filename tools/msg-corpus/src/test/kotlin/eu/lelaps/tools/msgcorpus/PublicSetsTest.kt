package eu.lelaps.tools.msgcorpus

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PublicSetsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noNetwork =
        OkHttpClient.Builder().addInterceptor(Interceptor { throw IOException("no download expected") }).build()

    private fun zip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("data.csv"))
            z.write(text.toByteArray())
            z.closeEntry()
        }
        return out.toByteArray()
    }

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun set(sha256: String) =
        PublicSet("test-set", "https://example.invalid/x.zip", sha256, "data.csv", { csv ->
            csv.lines().filter { it.isNotBlank() }.map { Item(it, Label.NORMAL, "en", Channel.SMS, "test") }
        })

    @Test
    fun `a kept copy in the repo is used without downloading`() {
        val bytes = zip("hello\nworld\n")
        val kept = tmp.newFolder("kept")
        File(kept, "test-set.zip").writeBytes(bytes)
        val items = PublicSets.load(set(sha(bytes)), tmp.newFolder("cache"), noNetwork, kept)
        assertEquals(listOf("hello", "world"), items.map { it.text })
    }

    @Test
    fun `a kept copy with another fingerprint is refused`() {
        val kept = tmp.newFolder("kept")
        File(kept, "test-set.zip").writeBytes(zip("changed\n"))
        val error = runCatching { PublicSets.load(set(sha(zip("hello\n"))), tmp.newFolder("cache"), noNetwork, kept) }
        assertTrue(error.exceptionOrNull()?.message.orEmpty().contains("SHA-256 mismatch"))
    }

    @Test
    fun `the repo keeps both public sets at their pinned fingerprints`() {
        PublicSets.all.forEach { s ->
            // Tests run from the repo root or from the module folder, depending on the build.
            val dir = listOf(Paths.kept, File("data/public")).firstOrNull { it.isDirectory } ?: Paths.kept
            val f = File(dir, "${s.id}.zip")
            assertTrue("${s.id} missing", f.exists())
            assertEquals(s.id, s.sha256, sha(f.readBytes()))
        }
    }
}
