package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.lists.BlockCategory
import eu.lelaps.core.lists.DomainMatcher
import eu.lelaps.core.lists.DomainSet
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class DnsFilterTest {
    private val events = mutableListOf<FilterEvent>()

    /** A real answer to query("…") with ID 1: built per name in [answerFor]. */
    private fun answerFor(name: String): ByteArray {
        val q = DnsMessage.buildQuery(1, name, DnsMessage.TYPE_A)
        return DnsMessage.errorResponse(q, DnsMessage.parseQuestion(q), DnsMessage.RCODE_NOERROR)
    }

    private var lastName = ""
    private var calls = 0

    private fun filter(
        mode: FilterMode = FilterMode(),
        rules: AppRules = AppRules(),
        upstream: UpstreamResolver =
            UpstreamResolver {
                calls++
                Outcome.Success(answerFor(DnsMessage.parseQuestion(it).name))
            },
    ) = DnsFilter(
        matcher = {
            DomainMatcher(
                threats = DomainSet.of(setOf("evil.example")),
                trackers = DomainSet.of(setOf("track.example")),
                held = DomainSet.of(setOf("prize.example")),
                spyware = DomainSet.of(setOf("c2.spy.example")),
            )
        },
        appRules = { rules },
        mode = { mode },
        upstream = { upstream },
        listener = { events += it },
    )

    private fun query(name: String) = DnsMessage.buildQuery(1, name, DnsMessage.TYPE_A)

    private fun ByteArray.answerCount() = ByteBuffer.wrap(this).getShort(6).toInt()

    @Test
    fun `threat is blocked without asking upstream`() =
        runTest {
            val resp = filter().handle(query("login.evil.example"), uid = 10100)!!
            assertEquals(1, resp.answerCount())
            assertEquals(0, calls)
            assertEquals(Decision.BLOCKED, events.single().decision)
            assertEquals(BlockCategory.THREAT, events.single().category)
        }

    @Test
    fun `warn mode forwards threat and reports warning`() =
        runTest {
            val resp = filter(FilterMode(blockThreats = false)).handle(query("evil.example"), 10100)
            assertArrayEquals(answerFor("evil.example"), resp)
            assertEquals(Decision.WARNED, events.single().decision)
        }

    @Test
    fun `a known spyware server is blocked even in warn mode (Phase 32)`() =
        runTest {
            val resp = filter(FilterMode(blockThreats = false)).handle(query("x.c2.spy.example"), 10100)!!
            assertEquals(0, calls)
            assertEquals(1, resp.answerCount()) // the blocked answer (0.0.0.0), never the real one
            assertEquals(Decision.BLOCKED, events.single().decision)
            assertEquals(BlockCategory.SPYWARE, events.single().category)
            // The list entry, so random sub-names of one server count as one server (one alert a day).
            assertEquals("c2.spy.example", events.single().entry)
        }

    @Test
    fun `a dangerous message's site is stopped even in warn mode`() =
        runTest {
            val resp = filter(FilterMode(blockThreats = false)).handle(query("prize.example"), 10100)!!
            assertEquals(1, resp.answerCount())
            assertEquals(0, calls)
            assertEquals(BlockCategory.HELD, events.single().category)
        }

    @Test
    fun `tracker allowed for excepted app`() =
        runTest {
            val f = filter(rules = AppRules(trackersAllowedUids = setOf(10200)))
            assertArrayEquals(answerFor("track.example"), f.handle(query("track.example"), 10200))
            assertEquals(1, f.handle(query("track.example"), 10300)!!.answerCount())
        }

    @Test
    fun `app without internet gets blocked answers for all names`() =
        runTest {
            val resp = filter(rules = AppRules(noInternetUids = setOf(10500))).handle(query("good.example"), 10500)!!
            assertEquals(1, resp.answerCount())
            assertTrue(events.single().appBlocked)
        }

    @Test
    fun `paused forwards everything`() =
        runTest {
            assertArrayEquals(
                answerFor("evil.example"),
                filter(FilterMode(active = false)).handle(query("evil.example"), 1),
            )
        }

    @Test
    fun `upstream failure returns servfail`() =
        runTest {
            val f = filter(upstream = { Outcome.Failure(AppError.Network("down")) })
            val resp = f.handle(query("good.example"), 1)!!
            assertEquals(DnsMessage.RCODE_SERVFAIL, DnsMessage.rcode(resp))
            assertEquals(Decision.FAILED, events.single().decision)
        }

    @Test
    fun `cname to tracker is blocked`() =
        runTest {
            val q = query("metrics.shop.example")
            val question = DnsMessage.parseQuestion(q)
            val target =
                byteArrayOf(5) + "track".toByteArray() + byteArrayOf(7) + "example".toByteArray() + byteArrayOf(0)
            val b = ByteBuffer.allocate(128)
            b.put(q, 0, question.questionEnd)
            b.putShort(2, 0x8180.toShort())
            b.putShort(6, 1)
            b.position(question.questionEnd)
            b.putShort(0xC00C.toShort()).putShort(5).putShort(1).putInt(60).putShort(target.size.toShort()).put(target)
            val answer = b.array().copyOf(b.position())
            val resp = filter(upstream = { Outcome.Success(answer) }).handle(q, 10100)!!
            assertEquals(1, resp.answerCount())
            assertTrue(events.single().viaCname)
        }

    @Test
    fun `bad query is dropped`() =
        runTest {
            assertEquals(null, filter().handle(byteArrayOf(1, 2), 1))
        }

    @Test
    fun `doh resolver posts dns message`() =
        runTest {
            val server = MockWebServer()
            server.enqueue(MockResponse.Builder().body(Buffer().write(byteArrayOf(1, 2, 3))).build())
            server.start()
            val doh = DohResolver(OkHttpClient(), server.url("/dns-query").toString(), emptyMap())
            val result = doh.resolve(query("a.example"))
            assertArrayEquals(byteArrayOf(1, 2, 3), result.getOrNull())
            val req = server.takeRequest()
            assertEquals("POST", req.method)
            assertEquals("application/dns-message", req.headers["Content-Type"])
            server.close()
        }

    @Test
    fun `fallback used when primary fails`() =
        runTest {
            val r =
                FallbackResolver(
                    { Outcome.Failure(AppError.Network("x")) },
                    { Outcome.Success(byteArrayOf(7)) },
                )
            assertArrayEquals(byteArrayOf(7), r.resolve(byteArrayOf()).getOrNull())
        }
}
