package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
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

/** Plain DNS over UDP to an IP address (user choice; not encrypted). */
class PlainResolver(
    private val server: InetAddress,
    private val port: Int = 53,
) : UpstreamResolver {
    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = TIMEOUT_MS
                    socket.connect(server, port)
                    socket.send(DatagramPacket(query, query.size, server, port))
                    val buf = ByteArray(MAX_UDP)
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    Outcome.Success(buf.copyOf(packet.length))
                }
            } catch (e: IOException) {
                Outcome.Failure(AppError.Network("UDP DNS failed", e))
            }
        }

    private companion object {
        const val TIMEOUT_MS = 4000
        const val MAX_UDP = 4096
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

/** Plain DNS to the first server that answers (e.g. the Wi-Fi network's own DNS servers). */
class MultiPlainResolver(
    private val servers: () -> List<InetAddress>,
) : UpstreamResolver {
    override suspend fun resolve(query: ByteArray): Outcome<ByteArray> {
        var last: Outcome<ByteArray> = Outcome.Failure(AppError.Unavailable("no network DNS servers"))
        for (server in servers()) {
            last = PlainResolver(server).resolve(query)
            if (last.isSuccess) return last
        }
        return last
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

    /** Plain DNS needs an IP address: no name lookup (that would need DNS itself). */
    fun validPlain(ip: String): Boolean =
        ipv4.matches(ip.trim()) || (ip.contains(':') && ip.trim().all { it.isLetterOrDigit() || it == ':' })
}
