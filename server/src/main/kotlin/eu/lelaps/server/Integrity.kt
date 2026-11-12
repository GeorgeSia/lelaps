package eu.lelaps.server

import com.google.auth.oauth2.GoogleCredentials
import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.outcomeOf
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** The parts of Google's Play Integrity verdict that Lelaps checks. */
@Serializable
data class IntegrityPayload(
    val requestDetails: RequestDetails,
    val appIntegrity: AppIntegrity,
    val deviceIntegrity: DeviceIntegrity,
)

@Serializable
data class RequestDetails(
    val requestPackageName: String,
    val requestHash: String? = null,
    val timestampMillis: String,
)

@Serializable
data class AppIntegrity(
    val appRecognitionVerdict: String,
    val packageName: String? = null,
    val certificateSha256Digest: List<String> = emptyList(),
)

@Serializable
data class DeviceIntegrity(
    val deviceRecognitionVerdict: List<String> = emptyList(),
)

@Serializable
private data class DecodeResponse(
    val tokenPayloadExternal: IntegrityPayload,
)

/** What a report's token must prove. Empty [certificates] = skip the signing-certificate check. */
data class IntegrityPolicy(
    val packageName: String,
    val certificates: Set<String>,
)

/** Real Lelaps app from Play, on a real phone, token made for this exact report, at most 10 minutes old. */
object IntegrityRules {
    const val MAX_AGE_MS = 10L * 60 * 1000

    fun check(
        p: IntegrityPayload,
        policy: IntegrityPolicy,
        expectedHash: String,
        now: Long,
    ): Outcome<Unit> {
        val at = p.requestDetails.timestampMillis.toLongOrNull() ?: 0L
        val device = p.deviceIntegrity.deviceRecognitionVerdict
        val certs = p.appIntegrity.certificateSha256Digest
        val problem =
            when {
                p.requestDetails.requestPackageName != policy.packageName -> "other package"
                p.requestDetails.requestHash != expectedHash -> "token for another request"
                at < now - MAX_AGE_MS || at > now + MAX_AGE_MS -> "token too old"
                p.appIntegrity.appRecognitionVerdict != "PLAY_RECOGNIZED" -> "app not from Play"
                policy.certificates.isNotEmpty() && certs.none { it in policy.certificates } -> "other signing key"
                "MEETS_DEVICE_INTEGRITY" !in device && "MEETS_STRONG_INTEGRITY" !in device -> "device not trusted"
                else -> null
            }
        return if (problem == null) Outcome.Success(Unit) else Outcome.Failure(AppError.Security(problem))
    }
}

/** Turns the app's token into Google's verdict. */
interface IntegrityDecoder {
    suspend fun decode(token: String): Outcome<IntegrityPayload>
}

/**
 * For local tests only (emulator against the server on the dev PC). Token "local-test:<request hash>".
 * [Config] refuses this mode in production.
 */
class LocalTestDecoder(
    private val packageName: String,
    private val clock: Clock,
) : IntegrityDecoder {
    fun decodeBlocking(token: String): Outcome<IntegrityPayload> {
        if (!token.startsWith(PREFIX)) return Outcome.Failure(AppError.Security("not a local test token"))
        return Outcome.Success(
            IntegrityPayload(
                RequestDetails(packageName, token.removePrefix(PREFIX), clock.nowMillis().toString()),
                AppIntegrity("PLAY_RECOGNIZED", packageName),
                DeviceIntegrity(listOf("MEETS_DEVICE_INTEGRITY")),
            ),
        )
    }

    override suspend fun decode(token: String) = decodeBlocking(token)

    companion object {
        const val PREFIX = "local-test:"
    }
}

/** Asks Google to decode the token (server-side decode with the service account). */
class GoogleDecoder(
    private val packageName: String,
    credentials: File,
    private val dispatchers: DispatcherProvider,
    private val endpoint: String = "https://playintegrity.googleapis.com",
) : IntegrityDecoder {
    private val creds =
        credentials
            .inputStream()
            .use { GoogleCredentials.fromStream(it) }
            .createScoped(listOf("https://www.googleapis.com/auth/playintegrity"))
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(TIMEOUT_S)).build()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun decode(token: String): Outcome<IntegrityPayload> =
        withContext(dispatchers.io) {
            outcomeOf {
                creds.refreshIfExpired()
                val access = requireNotNull(creds.accessToken?.tokenValue) { "no Google access token" }
                val body = buildJsonObject { put("integrity_token", token) }.toString()
                val request =
                    HttpRequest
                        .newBuilder(URI("$endpoint/v1/$packageName:decodeIntegrityToken"))
                        .header("Authorization", "Bearer $access")
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(TIMEOUT_S))
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build()
                val res = http.send(request, HttpResponse.BodyHandlers.ofString())
                require(res.statusCode() == HTTP_OK) { "integrity decode failed: ${res.statusCode()}" }
                json.decodeFromString(DecodeResponse.serializer(), res.body()).tokenPayloadExternal
            }
        }

    private companion object {
        const val TIMEOUT_S = 10L
        const val HTTP_OK = 200
    }
}
