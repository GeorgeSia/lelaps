package eu.lelaps.core.rules

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PackRepositoryTest {
    private val keys = EnvelopeSigner.generateKeyPair(SecureRandom(byteArrayOf(1)))
    private val signer = EnvelopeSigner("test", keys.first)
    private val verifier = EnvelopeVerifier(mapOf("test" to keys.second))

    private fun pack(version: Long) =
        RegionPack(
            type = "region",
            country = "GR",
            version = version,
            issuedAt = "2026-11-10",
            callingCode = "+30",
            languages = listOf("el", "en"),
            premiumPrefixes = listOf("+30901"),
            contacts = Contacts(police = Contact(mapOf("en" to "Police"), phone = "100")),
        )

    private fun signed(version: Long) = signer.sign(PackCodec.encodeRegion(pack(version)))

    private class MemStore : PackStore {
        val files = mutableMapOf<String, ByteArray>()

        override fun read(name: String) = files[name]

        override fun write(
            name: String,
            bytes: ByteArray,
        ) {
            files[name] = bytes
        }
    }

    @Test
    fun `verifier accepts good signature`() {
        val payload = "hello".encodeToByteArray()
        val result = verifier.verify(signer.sign(payload))
        assertEquals("hello", result.getOrNull()?.decodeToString())
    }

    @Test
    fun `verifier rejects changed payload`() {
        val tampered = signer.sign("hello".encodeToByteArray()).decodeToString().replace("aGVsbG8=", "SGVsbG8=")
        val result = verifier.verify(tampered.encodeToByteArray())
        assertTrue(result.errorOrNull() is AppError.Security)
    }

    @Test
    fun `verifier rejects unknown key`() {
        val other = EnvelopeSigner("other", EnvelopeSigner.generateKeyPair().first)
        val result = verifier.verify(other.sign("x".encodeToByteArray()))
        assertTrue(result.errorOrNull() is AppError.Security)
    }

    @Test
    fun `verifier rejects garbage`() {
        assertTrue(verifier.verify("not json".encodeToByteArray()).errorOrNull() is AppError.Parse)
    }

    @Test
    fun `loads built-in pack when cache is empty`() {
        val repo = PackRepository(MemStore(), { error("no network") }, { signed(1) }, verifier)
        assertEquals(1L, repo.region("GR").getOrNull()?.version)
    }

    @Test
    fun `falls back to built-in when cache is tampered`() {
        val store = MemStore().apply { files[PackNames.region("GR")] = "bad".encodeToByteArray() }
        val repo = PackRepository(store, { error("no network") }, { signed(1) }, verifier)
        assertEquals(1L, repo.region("GR").getOrNull()?.version)
    }

    @Test
    fun `update stores newer pack`() =
        runTest {
            val store = MemStore()
            val repo = PackRepository(store, { Outcome.Success(signed(5)) }, { signed(1) }, verifier)
            val result = repo.updateRegion("GR").getOrNull()
            assertEquals(PackRepository.UpdateResult.Updated(1, 5), result)
            assertEquals(5L, repo.region("GR").getOrNull()?.version)
        }

    @Test
    fun `update rejects older pack`() =
        runTest {
            val store = MemStore().apply { files[PackNames.region("GR")] = signed(7) }
            val repo = PackRepository(store, { Outcome.Success(signed(3)) }, { signed(1) }, verifier)
            assertEquals(PackRepository.UpdateResult.NoChange(7), repo.updateRegion("GR").getOrNull())
            assertEquals(7L, repo.region("GR").getOrNull()?.version)
        }

    @Test
    fun `update rejects bad signature and keeps current`() =
        runTest {
            val store = MemStore()
            val evil =
                EnvelopeSigner(
                    "test",
                    EnvelopeSigner.generateKeyPair().first,
                ).sign(PackCodec.encodeRegion(pack(9)))
            val repo = PackRepository(store, { Outcome.Success(evil) }, { signed(1) }, verifier)
            assertTrue(repo.updateRegion("GR").errorOrNull() is AppError.Security)
            assertEquals(1L, repo.region("GR").getOrNull()?.version)
        }

    @Test
    fun `region pack served as global is rejected`() {
        val repo = PackRepository(MemStore(), { error("x") }, { signed(1) }, verifier)
        assertTrue(repo.global().errorOrNull() != null)
        assertTrue(repo.region("CY").errorOrNull() is AppError.Security)
    }

    @Test
    fun `localized falls back to english`() {
        assertEquals("Police", mapOf("en" to "Police").localized("el"))
        assertEquals("Αστυνομία", mapOf("en" to "Police", "el" to "Αστυνομία").localized("el"))
    }
}
