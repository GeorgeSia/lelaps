package eu.lelaps.server

import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.community.ProtectedNumbers
import eu.lelaps.core.community.ReportCheck
import eu.lelaps.core.community.ReportRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.http.content.staticFiles
import io.ktor.server.request.ApplicationRequest
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.MessageDigest

/** Everything the routes need. Built in Main.kt (real) or in tests. */
class Deps(
    val store: Store,
    val decoder: IntegrityDecoder,
    val policy: IntegrityPolicy,
    val reporters: ReporterKeys,
    val exporter: Exporter,
    val adminToken: String,
    val clock: Clock,
    val senders: SenderNetworks,
    val guard: Guard,
    /** The connection's own address. Tests replace it: their engine reports "localhost". */
    val peer: (ApplicationRequest) -> String = { it.local.remoteAddress },
)

private const val TAG = "Server"
private const val DAILY_LIMIT = 10
private const val DAY_MS = 24L * 60 * 60 * 1000

/** Bytes. A report is a few hundred; admin commands are smaller. */
private const val MAX_BODY = 4096

/** Visible ASCII only, at most 8 KB (also the server's limit for all headers together). */
private val TOKEN = Regex("^[\\x21-\\x7E]{1,8192}$")
private val json = Json { ignoreUnknownKeys = true }

/**
 * Routes. No request logging: the server never writes IP addresses, numbers or report contents to its logs.
 * - POST /v1/reports            report from the app (Play Integrity token in X-Integrity-Token)
 * - GET  /data/numbers/<file>   signed lists for phones
 * - /admin/...                  operator commands (Bearer token)
 */
fun Application.lelaps(deps: Deps) {
    routing {
        get("/health") { call.respondText("ok") }

        post("/v1/reports") { call.report(deps) }

        staticFiles("/data/numbers", deps.exporter.numbersDir)

        route("/admin") {
            get("/names") {
                if (!call.isAdmin(deps)) return@get
                val body =
                    buildJsonObject {
                        putJsonArray("pending") { deps.store.names(Store.PENDING).forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("approved") { deps.store.names(Store.APPROVED).forEach { add(JsonPrimitive(it)) } }
                    }
                call.respondText(body.toString(), ContentType.Application.Json)
            }
            post("/names/approve") { call.nameStatus(deps, Store.APPROVED) }
            post("/names/reject") { call.nameStatus(deps, Store.REJECTED) }
            post("/remove") {
                if (!call.isAdmin(deps)) return@post
                val number = call.field("number")
                if (number == null || !ReportCheck.isNumber(number)) {
                    call.respond(HttpStatusCode.BadRequest)
                    return@post
                }
                deps.store.protect(number, deps.clock.nowMillis())
                call.respondText("removed")
            }
            post("/export") {
                if (!call.isAdmin(deps)) return@post
                when (val r = deps.exporter.run(deps.store, deps.clock.nowMillis())) {
                    is Outcome.Success ->
                        call.respondText(
                            buildJsonObject {
                                r.value.forEach { (k, v) ->
                                    put(k, v)
                                }
                            }.toString(),
                        )
                    is Outcome.Failure -> {
                        Log.error(TAG, r.error)
                        call.respond(HttpStatusCode.InternalServerError)
                    }
                }
            }
        }
    }
}

/**
 * Cheap checks first and Play Integrity last: every check there uses up Google's daily quota, so floods, replayed
 * tokens and big bodies stop before it. The app ID is chosen by the phone; [Guard] also counts per network.
 */
@Suppress("ReturnCount", "CyclomaticComplexMethod")
private suspend fun ApplicationCall.report(deps: Deps) {
    val token = request.headers["X-Integrity-Token"]
    if (token == null || !TOKEN.matches(token)) return respond(HttpStatusCode.Unauthorized)
    val body = bodyText() ?: return respond(HttpStatusCode.PayloadTooLarge)
    val sent =
        try {
            json.decodeFromString(ReportRequest.serializer(), body)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return respond(HttpStatusCode.BadRequest)
    val checked =
        when (val c = ReportCheck.check(sent)) {
            is Outcome.Success -> c.value
            is Outcome.Failure -> {
                Log.w(TAG, "report refused: ${c.error.message}")
                return respond(HttpStatusCode.BadRequest)
            }
        }
    val now = deps.clock.nowMillis()
    val reporter = deps.reporters.key(checked.appId)
    if (deps.store.countSince(reporter, now - DAY_MS) >= DAILY_LIMIT) return respond(HttpStatusCode.TooManyRequests)
    val forwarded = request.headers.getAll("X-Forwarded-For")?.joinToString(",")
    val network = deps.senders.of(deps.peer(request), forwarded)
    when (deps.guard.admitCheck(network, token)) {
        CheckGate.GO -> Unit
        CheckGate.BUSY -> return respond(HttpStatusCode.TooManyRequests)
        CheckGate.REPLAY -> return respond(HttpStatusCode.Unauthorized)
        CheckGate.NO_BUDGET -> return respond(HttpStatusCode.ServiceUnavailable)
    }
    val verdict =
        when (val d = deps.decoder.decode(token)) {
            is Outcome.Success -> IntegrityRules.check(d.value, deps.policy, sent.requestHash(), now)
            is Outcome.Failure -> d
        }
    if (verdict is Outcome.Failure) {
        Log.w(TAG, "integrity refused: ${verdict.error.message}")
        return respond(HttpStatusCode.Unauthorized)
    }
    when (deps.guard.admitReport(network, checked.number, reporter)) {
        ReportGate.STORE -> Unit
        ReportGate.BUSY -> return respond(HttpStatusCode.TooManyRequests)
        // This network already reported this number today under another app ID: answer the same, store nothing.
        ReportGate.SKIP -> return respond(HttpStatusCode.Accepted)
    }
    // Protected numbers: answer the same way, store nothing.
    if (!ProtectedNumbers.isProtected(checked.number, deps.store.protectedNumbers())) {
        deps.store.add(checked, reporter, now)
    }
    respond(HttpStatusCode.Accepted)
}

private suspend fun ApplicationCall.isAdmin(deps: Deps): Boolean {
    val given = request.headers["Authorization"]?.removePrefix("Bearer ")?.trim().orEmpty()
    val ok = MessageDigest.isEqual(given.encodeToByteArray(), deps.adminToken.encodeToByteArray())
    if (!ok) respond(HttpStatusCode.Unauthorized)
    return ok
}

/** The body as text, or null when it is over [MAX_BODY] bytes: a bigger body is never read into memory. */
private suspend fun ApplicationCall.bodyText(): String? {
    if ((request.contentLength() ?: 0L) > MAX_BODY) return null
    val bytes = receiveChannel().readRemaining(MAX_BODY + 1L).readByteArray()
    return if (bytes.size > MAX_BODY) null else bytes.decodeToString()
}

private suspend fun ApplicationCall.field(name: String): String? {
    val text = bodyText() ?: return null
    return try {
        (json.parseToJsonElement(text) as? JsonObject)?.get(name)?.jsonPrimitive?.content
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private suspend fun ApplicationCall.nameStatus(
    deps: Deps,
    status: String,
) {
    if (!isAdmin(deps)) return
    val name = field("name") ?: return respond(HttpStatusCode.BadRequest)
    if (deps.store.setNameStatus(name, status)) respondText(status) else respond(HttpStatusCode.NotFound)
}
