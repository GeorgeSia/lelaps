package eu.lelaps.core.data

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.community.CommunityConfig
import eu.lelaps.core.data.community.HttpSharedListSource
import eu.lelaps.core.data.net.bytesAtMost
import eu.lelaps.core.data.rules.HttpPackSource
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Security check L7: a bad or broken server cannot fill the phone's memory with a huge download. */
class DownloadCapTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun packs() = HttpPackSource(client, server.url("/").toString(), maxBytes = CAP)

    @Test
    fun `a pack bigger than the cap is refused, with or without a declared size`() =
        runTest {
            server.enqueue(MockResponse.Builder().body("x".repeat(5 * CAP.toInt())).build())
            server.enqueue(MockResponse.Builder().chunkedBody("x".repeat(5 * CAP.toInt()), 100).build())
            assertTrue(packs().fetch("global.pack") is Outcome.Failure)
            assertTrue(packs().fetch("global.pack") is Outcome.Failure)
        }

    @Test
    fun `a pack up to the cap is read whole`() =
        runTest {
            server.enqueue(MockResponse.Builder().chunkedBody("y".repeat(CAP.toInt()), 100).build())
            val got = packs().fetch("global.pack")
            assertArrayEquals("y".repeat(CAP.toInt()).toByteArray(), (got as Outcome.Success).value)
        }

    @Test
    fun `a shared number list without a declared size is capped too`() =
        runTest {
            server.enqueue(MockResponse.Builder().chunkedBody("z".repeat(5 * CAP.toInt()), 100).build())
            val source =
                HttpSharedListSource(client, CommunityConfig(server.url("/").toString(), 0, localTest = true), CAP)
            assertTrue(source.fetch("gr.bin") is Outcome.Failure)
        }

    @Test
    fun `reading stops one byte after the cap`() {
        server.enqueue(MockResponse.Builder().chunkedBody("w".repeat(CAP.toInt() + 1), 10).build())
        client.newCall(Request.Builder().url(server.url("/")).build()).execute().use { r ->
            assertNull(r.body.bytesAtMost(CAP))
        }
    }

    private companion object {
        const val CAP = 1_000L
    }
}
