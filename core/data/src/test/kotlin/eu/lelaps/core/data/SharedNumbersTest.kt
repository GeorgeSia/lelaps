package eu.lelaps.core.data

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.NumberList
import eu.lelaps.core.community.Reason
import eu.lelaps.core.data.community.CommunityConfig
import eu.lelaps.core.data.community.SharedNumbers
import eu.lelaps.core.rules.EnvelopeSigner
import eu.lelaps.core.rules.EnvelopeVerifier
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SharedNumbersTest {
    private val keys = EnvelopeSigner.generateKeyPair()
    private val signer = EnvelopeSigner("t1", keys.first)
    private val verifier = EnvelopeVerifier(mapOf("t1" to keys.second))
    private lateinit var dir: File
    private val served = mutableMapOf<String, Outcome<ByteArray?>>()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("shared").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun shared() = SharedNumbers(dir, { name -> served[name] ?: Outcome.Success(null) }, verifier)

    private fun list(
        version: Long,
        vararg e: ListEntry,
    ) = signer.sign(NumberList.write(version, e.toList()))

    private val scam = ListEntry("+306912345678", Reason.SCAM, null)
    private val cosmote = ListEntry("+302101234567", Reason.COMPANY, "Cosmote")
    private val names = listOf("numbers-30.bin", "numbers-abroad-GR.bin")

    @Test
    fun `file names come from the phone's country`() {
        assertEquals(names, SharedNumbers.names("+30", "GR"))
        assertEquals(emptyList<String>(), SharedNumbers.names(null, null))
    }

    @Test
    fun `downloaded lists answer calls and survive a restart`() =
        runTest {
            served["numbers-30.bin"] = Outcome.Success(list(2, scam, cosmote))
            served["numbers-abroad-GR.bin"] = Outcome.Success(list(2, ListEntry("+2250700000000", Reason.SCAM, null)))
            assertTrue(shared().update(names))
            val again = shared()
            assertEquals(Reason.SCAM, again.find("+306912345678")?.reason)
            assertEquals("Cosmote", again.find("+302101234567")?.company)
            assertNotNull(again.find("+2250700000000"))
            assertNull(again.find("+306900000000"))
        }

    @Test
    fun `badly signed list is refused and the old one kept`() =
        runTest {
            served["numbers-30.bin"] = Outcome.Success(list(2, scam))
            val s = shared()
            s.update(names)
            val other = EnvelopeSigner("t1", EnvelopeSigner.generateKeyPair().first)
            served["numbers-30.bin"] = Outcome.Success(other.sign(NumberList.write(3, emptyList())))
            assertFalse(s.update(names))
            assertNotNull(s.find("+306912345678"))
        }

    @Test
    fun `older list never replaces a newer one`() =
        runTest {
            served["numbers-30.bin"] = Outcome.Success(list(5, scam))
            val s = shared()
            s.update(names)
            served["numbers-30.bin"] = Outcome.Success(list(4))
            s.update(names)
            assertNotNull(s.find("+306912345678"))
        }

    @Test
    fun `list gone from the server is removed from the phone`() =
        runTest {
            served["numbers-30.bin"] = Outcome.Success(list(5, scam))
            val s = shared()
            s.update(names)
            served.remove("numbers-30.bin")
            assertTrue(s.update(names))
            assertNull(s.find("+306912345678"))
        }

    @Test
    fun `network failure keeps the old list and asks to retry`() =
        runTest {
            served["numbers-30.bin"] = Outcome.Success(list(5, scam))
            val s = shared()
            s.update(names)
            served["numbers-30.bin"] = Outcome.Failure(AppError.Network("offline"))
            assertFalse(s.update(names))
            assertNotNull(s.find("+306912345678"))
        }

    @Test
    fun `feature is off until the server and Play check are set up`() {
        assertFalse(CommunityConfig("", 0, localTest = false).enabled)
        assertFalse(CommunityConfig("https://api.lelaps.eu/", 0, localTest = false).enabled)
        assertTrue(CommunityConfig("https://api.lelaps.eu/", 123, localTest = false).enabled)
        assertTrue(CommunityConfig("http://127.0.0.1:8080/", 0, localTest = true).enabled)
    }
}
