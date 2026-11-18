package eu.lelaps.core.rules

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedKeysTest {
    @Test
    fun `release data files trust only the release list key`() {
        assertEquals(setOf("rel1"), TrustedKeys.dataKeys(allowDevKey = false).keys)
    }

    @Test
    fun `release community files trust only the server key`() {
        assertEquals(setOf("srv1"), TrustedKeys.communityKeys(allowDevKey = false).keys)
    }

    @Test
    fun `debug and local test builds also trust the dev key`() {
        assertEquals(setOf("rel1", "dev1"), TrustedKeys.dataKeys(allowDevKey = true).keys)
        assertEquals(setOf("srv1", "dev1"), TrustedKeys.communityKeys(allowDevKey = true).keys)
    }

    @Test
    fun `server key cannot sign packs or lists`() {
        val (priv, _) = EnvelopeSigner.generateKeyPair()
        val signedByServerId = EnvelopeSigner("srv1", priv).sign("{}".encodeToByteArray())
        val result = TrustedKeys.data(allowDevKey = true).verify(signedByServerId)
        assertTrue(result is Outcome.Failure && result.error is AppError.Security)
    }

    @Test
    fun `every key is a 32 byte Ed25519 public key`() {
        (TrustedKeys.dataKeys(true) + TrustedKeys.communityKeys(true)).values.forEach {
            assertEquals(32, it.size)
        }
    }
}
