package eu.lelaps.server

import eu.lelaps.core.common.Outcome
import eu.lelaps.core.community.NumberList
import eu.lelaps.core.community.Reason
import eu.lelaps.core.community.ReportRequest
import eu.lelaps.core.rules.EnvelopeSigner
import eu.lelaps.core.rules.EnvelopeVerifier
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

class ServerTest {
    private val admin = "x".repeat(40)
    private var now = 1_800_000_000_000L
    private val hour = 60L * 60 * 1000
    private lateinit var dir: File
    private lateinit var store: Store
    private lateinit var deps: Deps
    private val keys = EnvelopeSigner.generateKeyPair()
    private var decodes = 0
    private var lastSender = 0

    /** Counts the calls that would go to Google. */
    private val decoder =
        object : IntegrityDecoder {
            private val local = LocalTestDecoder("eu.lelaps.app") { now }

            override suspend fun decode(token: String) = local.decode(token).also { decodes++ }
        }

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("lelaps-server").toFile()
        store = Store.open(File(dir, "db.sqlite"))
    }

    @After
    fun tearDown() {
        store.close()
        dir.deleteRecursively()
    }

    /** Requests come through the HTTPS proxy at 10.9.0.1 (trusted), which names the sender in X-Forwarded-For. */
    private fun app(
        limits: GuardLimits = GuardLimits(),
        peer: String = "10.9.0.1",
        block: suspend ApplicationTestBuilder.() -> Unit,
    ) = testApplication {
        deps =
            Deps(
                store = store,
                decoder = decoder,
                policy = IntegrityPolicy("eu.lelaps.app", emptySet()),
                reporters = ReporterKeys(ByteArray(32) { 3 }),
                exporter = Exporter(EnvelopeSigner("t1", keys.first), File(dir, "export")),
                adminToken = admin,
                clock = { now },
                senders = SenderNetworks(IpRange.parseList("10.9.0.0/16")!!),
                guard = Guard({ now }, limits),
                peer = { peer },
            )
        application { lelaps(deps) }
        block()
    }

    private fun report(
        number: String = "+306912345678",
        reason: Reason = Reason.SCAM,
        company: String? = null,
        country: String = "GR",
        appId: String = UUID.randomUUID().toString(),
    ) = ReportRequest(number, reason, company, country, appId)

    /** Each report comes from another network unless [from] says otherwise. */
    private suspend fun HttpClient.send(
        r: ReportRequest,
        token: String = "local-test:" + r.requestHash(),
        from: String = "192.0.2.${++lastSender}",
    ): HttpResponse =
        post("/v1/reports") {
            header("X-Integrity-Token", token)
            header("X-Forwarded-For", from)
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(ReportRequest.serializer(), r))
        }

    private suspend fun HttpClient.list(file: String): NumberList? {
        val res = get("/data/numbers/$file")
        if (res.status != HttpStatusCode.OK) return null
        val payload = EnvelopeVerifier(mapOf("t1" to keys.second)).verify(res.bodyAsBytes())
        return (NumberList.parse((payload as Outcome.Success).value) as Outcome.Success).value
    }

    private suspend fun HttpClient.export() =
        assertEquals(HttpStatusCode.OK, post("/admin/export") { bearerAuth(admin) }.status)

    @Test
    fun `health check answers`() =
        app {
            assertEquals("ok", client.get("/health").bodyAsText())
        }

    @Test
    fun `a checked report is accepted`() =
        app {
            assertEquals(HttpStatusCode.Accepted, client.send(report()).status)
        }

    @Test
    fun `report without a valid token is refused`() =
        app {
            assertEquals(HttpStatusCode.Unauthorized, client.send(report(), token = "nothing").status)
            val other = report(number = "+306900000000")
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.send(report(), token = "local-test:" + other.requestHash()).status,
            )
        }

    @Test
    fun `bad report is refused`() =
        app {
            assertEquals(HttpStatusCode.BadRequest, client.send(report(number = "12345")).status)
            val res =
                client.post("/v1/reports") {
                    header("X-Integrity-Token", "local-test:x")
                    contentType(ContentType.Application.Json)
                    setBody("{not json")
                }
            assertEquals(HttpStatusCode.BadRequest, res.status)
        }

    @Test
    fun `one phone can send ten reports a day`() =
        app {
            val id = UUID.randomUUID().toString()
            repeat(10) {
                assertEquals(
                    HttpStatusCode.Accepted,
                    client.send(report(number = "+30691000000$it", appId = id)).status,
                )
            }
            assertEquals(
                HttpStatusCode.TooManyRequests,
                client.send(report(number = "+306919999999", appId = id)).status,
            )
            assertEquals("the 11th is refused before Play Integrity", 10, decodes)
            now += 25L * 60 * 60 * 1000
            assertEquals(HttpStatusCode.Accepted, client.send(report(number = "+306919999999", appId = id)).status)
        }

    @Test
    fun `three app ids from one network count as one phone`() =
        app {
            repeat(3) { assertEquals(HttpStatusCode.Accepted, client.send(report(), from = "198.51.100.7").status) }
            client.export()
            assertNull(client.list("numbers-30.bin")?.find("+306912345678"))
            client.send(report(), from = "198.51.100.8")
            client.send(report(), from = "2001:db8:1:2::5")
            client.export()
            assertNotNull(client.list("numbers-30.bin")!!.find("+306912345678"))
        }

    @Test
    fun `a token works only once`() =
        app {
            val r = report()
            assertEquals(HttpStatusCode.Accepted, client.send(r).status)
            assertEquals(HttpStatusCode.Unauthorized, client.send(r).status)
            assertEquals(1, decodes)
        }

    @Test
    fun `odd tokens are refused without asking Google`() =
        app {
            assertEquals(HttpStatusCode.Unauthorized, client.send(report(), token = "a b").status)
            assertEquals(HttpStatusCode.Unauthorized, client.send(report(), token = "x".repeat(8193)).status)
            assertEquals(0, decodes)
        }

    @Test
    fun `a big request is refused unread`() =
        app {
            val res =
                client.post("/v1/reports") {
                    header("X-Integrity-Token", "local-test:x")
                    contentType(ContentType.Application.Json)
                    setBody("{\"number\":\"" + "1".repeat(5000) + "\"}")
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, res.status)
            assertEquals(0, decodes)
            val admin =
                client.post("/admin/remove") {
                    bearerAuth(admin)
                    contentType(ContentType.Application.Json)
                    setBody("{\"number\":\"+306912345678\",\"pad\":\"" + "x".repeat(5000) + "\"}")
                }
            assertEquals(HttpStatusCode.BadRequest, admin.status)
        }

    @Test
    fun `a flood from one network stops before Play Integrity`() =
        app {
            val codes = (1..25).map { client.send(report(), token = "fake-$it", from = "203.0.113.66").status }
            assertEquals(List(20) { HttpStatusCode.Unauthorized } + List(5) { HttpStatusCode.TooManyRequests }, codes)
            assertEquals(20, decodes)
            assertEquals(HttpStatusCode.Accepted, client.send(report(), from = "203.0.113.67").status)
            now += hour
            assertEquals(HttpStatusCode.Accepted, client.send(report(), from = "203.0.113.66").status)
        }

    @Test
    fun `Integrity checks stop at the daily budget`() =
        app(GuardLimits(checksPerDay = 2)) {
            repeat(2) { assertEquals(HttpStatusCode.Accepted, client.send(report()).status) }
            assertEquals(HttpStatusCode.ServiceUnavailable, client.send(report()).status)
            assertEquals(2, decodes)
            now += 24 * hour
            assertEquals(HttpStatusCode.Accepted, client.send(report()).status)
        }

    @Test
    fun `one network sends a few reports a day`() =
        app(GuardLimits(reportsPerDay = 3)) {
            val codes = (1..4).map { client.send(report(number = "+30691000000$it"), from = "203.0.113.70").status }
            assertEquals(List(3) { HttpStatusCode.Accepted } + HttpStatusCode.TooManyRequests, codes)
        }

    @Test
    fun `a direct connection cannot choose its sender`() =
        app(GuardLimits(reportsPerDay = 2), peer = "203.0.113.5") {
            // A new made-up X-Forwarded-For each time: not from the trusted proxy, so the connection's address counts.
            val codes = (1..3).map { client.send(report(number = "+30691000000$it")).status }
            assertEquals(List(2) { HttpStatusCode.Accepted } + HttpStatusCode.TooManyRequests, codes)
        }

    @Test
    fun `three phones put a scam number on the country list`() =
        app {
            repeat(2) { client.send(report()) }
            client.export()
            assertNull(client.list("numbers-30.bin")!!.find("+306912345678"))
            client.send(report())
            client.export()
            assertEquals(Reason.SCAM, client.list("numbers-30.bin")!!.find("+306912345678")!!.reason)
        }

    @Test
    fun `foreign numbers reported in Greece go to the Greek abroad list`() =
        app {
            repeat(3) { client.send(report(number = "+2250700000000")) }
            client.export()
            assertNotNull(client.list("numbers-abroad-GR.bin")!!.find("+2250700000000"))
            assertNotNull(client.list("numbers-225.bin")!!.find("+2250700000000"))
            assertNull(client.list("numbers-30.bin")!!.find("+2250700000000"))
        }

    @Test
    fun `typed company name shows only after approval`() =
        app {
            repeat(5) { client.send(report(number = "+302101234567", reason = Reason.COMPANY, company = "Cosmote")) }
            client.export()
            assertNull(client.list("numbers-30.bin")!!.find("+302101234567")!!.company)
            val pending = client.get("/admin/names") { bearerAuth(admin) }.bodyAsText()
            assertTrue(pending, pending.contains("Cosmote"))
            client.post("/admin/names/approve") {
                bearerAuth(admin)
                contentType(ContentType.Application.Json)
                setBody("""{"name":"Cosmote"}""")
            }
            client.export()
            assertEquals("Cosmote", client.list("numbers-30.bin")!!.find("+302101234567")!!.company)
        }

    @Test
    fun `operator removal takes the number off and keeps it off`() =
        app {
            repeat(3) { client.send(report()) }
            val res =
                client.post("/admin/remove") {
                    bearerAuth(admin)
                    contentType(ContentType.Application.Json)
                    setBody("""{"number":"+306912345678"}""")
                }
            assertEquals(HttpStatusCode.OK, res.status)
            repeat(3) { client.send(report()) }
            client.export()
            // No stored report left, so there may be no file at all: phones treat "not found" as an empty list.
            assertNull(client.list("numbers-30.bin")?.find("+306912345678"))
        }

    @Test
    fun `admin needs the token`() =
        app {
            assertEquals(HttpStatusCode.Unauthorized, client.get("/admin/names").status)
            assertEquals(HttpStatusCode.Unauthorized, client.post("/admin/export") { bearerAuth("wrong") }.status)
        }

    @Test
    fun `numbers leave the list one year after the last report`() =
        app {
            repeat(3) { client.send(report()) }
            client.export()
            assertNotNull(client.list("numbers-30.bin")!!.find("+306912345678"))
            now += 366L * 24 * 60 * 60 * 1000
            client.export()
            val list = client.list("numbers-30.bin")
            assertNotNull("old file is rewritten, not left behind", list)
            assertNull(list!!.find("+306912345678"))
        }
}
