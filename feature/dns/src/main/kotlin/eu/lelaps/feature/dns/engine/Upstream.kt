package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.settings.DnsServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocketFactory

/** Sends a DNS query to the real DNS server and returns the answer. */
fun interface UpstreamResolver {
    suspend fun resolve(query: ByteArray): Outcome<ByteArray>
}

/** DNS over HTTPS (RFC 8484), POST application/dns-message. Default: Quad9. */
class DohResolver(
    baseClient: OkHttpClient,
    private val url: String,
    bootstrap: Map<String, List<InetAddress>> = QUAD9_BOOTSTRAP,
) : UpstreamResolver {
    private val client =
        baseClient
            .newBuilder()
            .dns(BootstrapDns(bootstrap))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("Accept", MEDIA)
                        .post(query.toRequestBody(MEDIA.toMediaType()))
                        .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Outcome.Failure(AppError.Network("DoH HTTP ${response.code}"))
                    } else {
                        Outcome.Success(response.body.bytes())
                    }
                }
            } catch (e: IOException) {
                Outcome.Failure(AppError.Network("DoH failed", e))
            } catch (e: IllegalArgumentException) {
                Outcome.Failure(AppError.Invalid("bad DoH address", e))
            }
        }

    /** System DNS first (our app is outside the VPN), then fixed addresses. */
    private class BootstrapDns(
        private val fixed: Map<String, List<InetAddress>>,
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: UnknownHostException) {
                fixed[hostname] ?: throw e
            }
    }

    companion object {
        private const val MEDIA = "application/dns-message"
        val QUAD9_BOOTSTRAP: Map<String, List<InetAddress>> =
            mapOf(
                "dns.quad9.net" to
                    listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9").map { InetAddress.getByName(it) },
            )
    }
}

/** DNS over TLS (RFC 7858), port 853, 2-byte length prefix. */
class DotResolver(
    private val host: String,
    private val port: Int = 853,
    private val socketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
) : UpstreamResolver {
    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(TIMEOUT_MS.toLong()) {
                    val plain = java.net.Socket()
                    plain.connect(InetSocketAddress(host, port), TIMEOUT_MS)
                    // Wrap with the host name so SNI is sent, then check the certificate name (not only the chain).
                    (socketFactory.createSocket(plain, host, port, true) as javax.net.ssl.SSLSocket).use { socket ->
                        socket.soTimeout = TIMEOUT_MS
                        socket.startHandshake()
                        if (!javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(
                                host,
                                socket.session,
                            )
                        ) {
                            throw javax.net.ssl.SSLPeerUnverifiedException("DoT certificate does not match $host")
                        }
                        val out = DataOutputStream(socket.getOutputStream())
                        out.writeShort(query.size)
                        out.write(query)
                        out.flush()
                        val input = DataInputStream(socket.getInputStream())
                        val len = input.readUnsignedShort()
                        if (len > MAX_ANSWER) throw IOException("DoT answer too large")
                        val answer = ByteArray(len)
                        input.readFully(answer)
                        Outcome.Success(answer)
                    }
                }
            } catch (e: IOException) {
                Outcome.Failure(AppError.Network("DoT failed", e))
            } catch (e: IllegalArgumentException) {
                Outcome.Failure(AppError.Invalid("bad DoT address", e))
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                Outcome.Failure(AppError.Network("DoT timeout", e))
            }
        }

    private companion object {
        const val TIMEOUT_MS = 5000
        const val MAX_ANSWER = 16_384
    }
}

/**
 * Skips a resolver for [coolDownMs] after [maxFailures] failures in a row, so a blocked DoH server
 * does not slow every lookup. Uses [next] meanwhile.
 */
class CircuitResolver(
    private val primary: UpstreamResolver,
    private val next: UpstreamResolver,
    private val maxFailures: Int = 3,
    private val coolDownMs: Long = 60_000,
    private val now: () -> Long = System::currentTimeMillis,
) : UpstreamResolver {
    @Volatile private var failures = 0

    @Volatile private var openUntil = 0L

    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> {
        if (now() < openUntil) return next.resolve(query)
        val r = primary.resolve(query)
        if (r.isSuccess) {
            failures = 0
            return r
        }
        if (++failures >= maxFailures) {
            openUntil = now() + coolDownMs
            failures = 0
        }
        return next.resolve(query)
    }
}

/** Tries the main resolver, then the fallback (Quad9) if the user's custom server fails (development-steps 3.13). */
class FallbackResolver(
    private val primary: UpstreamResolver,
    private val fallback: UpstreamResolver?,
) : UpstreamResolver {
    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> {
        val first = primary.resolve(query)
        if (first.isSuccess || fallback == null) return first
        return fallback.resolve(query)
    }
}

/** Checks a custom DNS server address before it is saved (development-steps 3.13). */
object DnsAddress {
    private val ipv4 = Regex("^((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)$")
    private val host = Regex("^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,}$")

    fun validDoh(url: String): Boolean {
        val u = url.trim().lowercase()
        if (!u.startsWith("https://")) return false
        val h = u.removePrefix("https://").substringBefore('/').substringBefore(':')
        return host.matches(h) || ipv4.matches(h)
    }

    fun validDot(name: String): Boolean = host.matches(name.trim().lowercase())
}

/**
 * Phase 25: lookups leave the phone encrypted only (https, or TLS as backup). Never plain: plain lookups can be
 * read or changed by anyone on the network. If every encrypted route is blocked, the lookup fails.
 */
object SecureChain {
    const val QUAD9_TLS_HOST = "dns.quad9.net"

    fun encrypted(server: DnsServer): Boolean =
        when (server.kind) {
            DnsServer.Kind.DOH -> DnsAddress.validDoh(server.address)
            DnsServer.Kind.DOT -> DnsAddress.validDot(server.address)
            DnsServer.Kind.PLAIN -> false
        }

    /** The server really used: a saved plain (old versions) or broken server becomes Quad9. */
    fun effective(server: DnsServer): DnsServer =
        if (encrypted(server)) server.copy(address = server.address.trim()) else DnsServer.QUAD9

    /** Own server (if any) -> Quad9 https -> Quad9 TLS. A blocked step is skipped for a minute ([CircuitResolver]). */
    fun build(
        custom: UpstreamResolver?,
        quad9Https: UpstreamResolver,
        quad9Tls: UpstreamResolver,
    ): UpstreamResolver {
        val quad9 = CircuitResolver(quad9Https, quad9Tls)
        return if (custom == null) quad9 else CircuitResolver(custom, quad9)
    }
}

/** Reports how many lookups failed in a row (0 after an answer), for the "network blocks safe checks" notice. */
class WatchedResolver(
    private val inner: UpstreamResolver,
    private val onResult: (failuresInRow: Int) -> Unit,
) : UpstreamResolver {
    private val failures = AtomicInteger(0)

    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> {
        val r = inner.resolve(query)
        val n =
            if (r.isSuccess) {
                failures.set(0)
                0
            } else {
                failures.incrementAndGet()
            }
        onResult(n)
        return r
    }
}

/** Phase 25: why an own server is refused before saving. */
object ServerCheck {
    enum class Problem { NOT_ENCRYPTED, INVALID }

    private val ipLike = Regex("^[0-9.]+$|^[0-9a-f:]*:[0-9a-f:]*$")

    fun problem(server: DnsServer): Problem? {
        if (server == DnsServer.QUAD9 || SecureChain.encrypted(server)) return null
        val a = server.address.trim().lowercase()
        return when {
            server.kind == DnsServer.Kind.PLAIN -> Problem.NOT_ENCRYPTED
            a.startsWith("http://") -> Problem.NOT_ENCRYPTED
            ipLike.matches(a) -> Problem.NOT_ENCRYPTED
            else -> Problem.INVALID
        }
    }
}
