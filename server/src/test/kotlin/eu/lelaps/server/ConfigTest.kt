package eu.lelaps.server

import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ConfigTest {
    private val secret = Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
    private val base =
        mapOf(
            "LELAPS_ENV" to "local",
            "LELAPS_DATA_DIR" to "build/tmp/cfg",
            "LELAPS_REPORTER_SECRET" to secret,
            "LELAPS_SIGNING_KEY" to secret,
            "LELAPS_SIGNING_KEY_ID" to "dev1",
            "LELAPS_ADMIN_TOKEN" to "a".repeat(32),
            "LELAPS_INTEGRITY" to "local-test",
        )

    @Test
    fun `local setup with test tokens is fine`() {
        val c = (Config.fromEnv(base) as Outcome.Success).value
        assertEquals(IntegrityMode.LOCAL_TEST, c.integrity)
        assertEquals(8080, c.port)
        assertEquals("eu.lelaps.app", c.packageName)
    }

    @Test
    fun `production never accepts test tokens`() {
        assertTrue(Config.fromEnv(base + ("LELAPS_ENV" to "production")) is Outcome.Failure)
    }

    @Test
    fun `google mode needs the service account file`() {
        assertTrue(Config.fromEnv(base + ("LELAPS_INTEGRITY" to "google")) is Outcome.Failure)
    }

    @Test
    fun `weak secrets are refused`() {
        assertTrue(Config.fromEnv(base + ("LELAPS_ADMIN_TOKEN" to "short")) is Outcome.Failure)
        assertTrue(Config.fromEnv(base + ("LELAPS_REPORTER_SECRET" to "c2hvcnQ=")) is Outcome.Failure)
        assertTrue(Config.fromEnv(base - "LELAPS_SIGNING_KEY") is Outcome.Failure)
    }

    private fun production(keyId: String): Map<String, String> {
        val credentials = java.io.File.createTempFile("play-integrity", ".json").apply { deleteOnExit() }
        return base +
            mapOf(
                "LELAPS_ENV" to "production",
                "LELAPS_INTEGRITY" to "google",
                "LELAPS_GOOGLE_CREDENTIALS" to credentials.path,
                "LELAPS_SIGNING_KEY_ID" to keyId,
                "LELAPS_TRUSTED_PROXIES" to "172.16.0.0/12",
            )
    }

    @Test
    fun `production signs only with the key that Play builds trust`() {
        assertTrue(Config.fromEnv(production("srv1")) is Outcome.Success)
        assertTrue(Config.fromEnv(production("dev1")) is Outcome.Failure)
        assertTrue(Config.fromEnv(production("rel1")) is Outcome.Failure)
    }

    @Test
    fun `production must name the HTTPS proxy`() {
        assertTrue(Config.fromEnv(production("srv1") - "LELAPS_TRUSTED_PROXIES") is Outcome.Failure)
        val none = Config.fromEnv(production("srv1") + ("LELAPS_TRUSTED_PROXIES" to "none"))
        assertEquals(emptyList<IpRange>(), (none as Outcome.Success).value.trustedProxies)
        assertTrue((Config.fromEnv(production("srv1")) as Outcome.Success).value.onePhonePerNetwork)
        assertTrue(Config.fromEnv(base + ("LELAPS_TRUSTED_PROXIES" to "caddy")) is Outcome.Failure)
        val local = (Config.fromEnv(base) as Outcome.Success).value
        assertEquals(emptyList<IpRange>(), local.trustedProxies)
        assertTrue("local tests send from one computer", !local.onePhonePerNetwork)
    }

    @Test
    fun `daily Integrity budget stays below Google's quota`() {
        assertEquals(8000, (Config.fromEnv(base) as Outcome.Success).value.integrityDailyMax)
        val set = Config.fromEnv(base + ("LELAPS_INTEGRITY_DAILY_MAX" to "500"))
        assertEquals(500, (set as Outcome.Success).value.integrityDailyMax)
        assertTrue(Config.fromEnv(base + ("LELAPS_INTEGRITY_DAILY_MAX" to "0")) is Outcome.Failure)
        assertTrue(Config.fromEnv(base + ("LELAPS_INTEGRITY_DAILY_MAX" to "many")) is Outcome.Failure)
    }
}
