package eu.lelaps.feature.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

class PrivacyToolsTest {
    /** Builds a minimal DEX with a string table only. */
    private fun fakeDex(strings: List<String>): ByteArray {
        val header = 0x70
        val ids = ByteBuffer.allocate(strings.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        val data = ByteArrayOutputStream()
        val dataStart = header + strings.size * 4
        strings.forEach { s ->
            ids.putInt(dataStart + data.size())
            data.write(s.length) // ULEB128 for short strings
            data.write(s.toByteArray())
            data.write(0)
        }
        val out = ByteBuffer.allocate(dataStart + data.size()).order(ByteOrder.LITTLE_ENDIAN)
        out.put("dex\n035\u0000".toByteArray())
        out.putInt(0x38, strings.size)
        out.putInt(0x3C, header)
        out.position(header)
        out.put(ids.array())
        out.put(data.toByteArray())
        return out.array()
    }

    @Test
    fun `finds trackers in dex strings`() {
        val dex =
            fakeDex(
                listOf(
                    "Lcom/appsflyer/AppsFlyerLib;",
                    "Lcom/google/firebase/analytics/FirebaseAnalytics;",
                    "Lcom/example/myapp/MainActivity;",
                    "hello",
                ),
            )
        val found = HashSet<String>()
        DexReader.readStrings(dex.inputStream(), found)
        val names = TrackerSignatures.match(found).map { it.name }.toSet()
        assertEquals(setOf("AppsFlyer", "Google Firebase Analytics"), names)
    }

    @Test
    fun `no trackers in clean app`() {
        val found = HashSet<String>()
        DexReader.readStrings(fakeDex(listOf("Lorg/example/Clean;")).inputStream(), found)
        assertTrue(TrackerSignatures.match(found).isEmpty())
    }

    @Test
    fun `unused after 90 days`() {
        val now = TimeUnit.DAYS.toMillis(1000)
        assertTrue(PermissionReview.isUnused(null, now))
        assertTrue(PermissionReview.isUnused(now - TimeUnit.DAYS.toMillis(120), now))
        assertFalse(PermissionReview.isUnused(now - TimeUnit.DAYS.toMillis(10), now))
    }

    @Test
    fun `gdpr letters cite the right article`() {
        val base =
            GdprLetter.Input(
                GdprLetter.Kind.ACCESS,
                GdprLetter.Law.EU,
                "en",
                "Shop Ltd",
                "Maria P.",
                "maria@example.com",
            )
        assertTrue(GdprLetter.body(base).contains("Article 15"))
        assertTrue(GdprLetter.subject(base.copy(kind = GdprLetter.Kind.ERASURE)).contains("Article 17"))
        assertTrue(
            GdprLetter.body(base.copy(law = GdprLetter.Law.UK)).contains("UK General Data Protection Regulation"),
        )
        val el = GdprLetter.body(base.copy(language = "el", kind = GdprLetter.Kind.ERASURE))
        assertTrue(el.contains("άρθρο 17"))
        assertTrue(el.contains("Shop Ltd"))
        assertTrue(el.contains("Αρχή Προστασίας Δεδομένων"))
    }
}
