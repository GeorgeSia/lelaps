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
            )
    }

    @Test
    fun `production signs only with the key that Play builds trust`() {
        assertTrue(Config.fromEnv(production("srv1")) is Outcome.Success)
        assertTrue(Config.fromEnv(production("dev1")) is Outcome.Failure)
        assertTrue(Config.fromEnv(production("rel1")) is Outcome.Failure)
    }
}
