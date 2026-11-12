package eu.lelaps.server

import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityRulesTest {
    private val now = 1_800_000_000_000L
    private val policy = IntegrityPolicy(packageName = "eu.lelaps.app", certificates = setOf("cert1"))

    private fun payload(
        pkg: String = "eu.lelaps.app",
        hash: String = "h1",
        at: Long = now - 1_000,
        app: String = "PLAY_RECOGNIZED",
        device: List<String> = listOf("MEETS_DEVICE_INTEGRITY"),
        certs: List<String> = listOf("cert1"),
    ) = IntegrityPayload(
        RequestDetails(pkg, hash, at.toString()),
        AppIntegrity(app, pkg, certs),
        DeviceIntegrity(device),
    )

    private fun ok(p: IntegrityPayload) = IntegrityRules.check(p, policy, "h1", now) is Outcome.Success

    @Test
    fun `real app on a real phone for this report passes`() {
        assertTrue(ok(payload()))
        assertTrue(ok(payload(device = listOf("MEETS_BASIC_INTEGRITY", "MEETS_DEVICE_INTEGRITY"))))
    }

    @Test
    fun `token made for another report is refused`() {
        assertTrue(!ok(payload(hash = "other")))
    }

    @Test
    fun `token for another app is refused`() {
        assertTrue(!ok(payload(pkg = "com.fake.app")))
    }

    @Test
    fun `app not installed from Play is refused`() {
        assertTrue(!ok(payload(app = "UNRECOGNIZED_VERSION")))
        assertTrue(!ok(payload(certs = listOf("someone-else"))))
    }

    @Test
    fun `emulator or rooted phone is refused`() {
        assertTrue(!ok(payload(device = emptyList())))
        assertTrue(!ok(payload(device = listOf("MEETS_BASIC_INTEGRITY"))))
    }

    @Test
    fun `old token is refused`() {
        assertTrue(!ok(payload(at = now - 11 * 60 * 1000)))
    }

    @Test
    fun `no certificate list in the policy skips that check`() {
        val open = policy.copy(certificates = emptySet())
        assertTrue(IntegrityRules.check(payload(certs = listOf("x")), open, "h1", now) is Outcome.Success)
    }

    @Test
    fun `local test tokens work only outside production`() {
        val local = LocalTestDecoder("eu.lelaps.app") { now }
        val p = (local.decodeBlocking("local-test:h1") as Outcome.Success).value
        assertTrue(IntegrityRules.check(p, policy.copy(certificates = emptySet()), "h1", now) is Outcome.Success)
        assertTrue(local.decodeBlocking("something else") is Outcome.Failure)
    }
}
