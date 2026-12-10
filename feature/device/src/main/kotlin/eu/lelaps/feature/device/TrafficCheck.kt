package eu.lelaps.feature.device

import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings
import eu.lelaps.core.common.Log
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.security.auth.x500.X500Principal

/** Phase 27.2: settings that let someone read the phone's internet traffic. Pure rules. */
object TrafficRules {
    /** Certificates a person (or an app with their OK) added; the system ones start with "system:". */
    fun userCertificates(aliases: List<String>): List<String> = aliases.filter { it.startsWith("user:") }

    /** The readable name of a certificate subject (RFC 2253): its CN, else its O, else the whole subject. */
    fun certName(subject: String): String {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        for (c in subject) {
            when {
                escaped -> current.append(c).also { escaped = false }
                c == '\\' -> escaped = true
                c == ',' -> parts += current.toString().also { current.clear() }
                else -> current.append(c)
            }
        }
        parts += current.toString()
        val fields =
            parts.mapNotNull { p ->
                p.indexOf('=').takeIf { it > 0 }?.let {
                    p.substring(0, it).trim().uppercase() to
                        p.substring(it + 1).trim()
                }
            }
        return fields.firstOrNull { it.first == "CN" }?.second
            ?: fields.firstOrNull { it.first == "O" }?.second
            ?: subject
    }

    /** "host:port" of a proxy, or the host of its auto-config file; null when none is set. */
    fun proxy(
        host: String?,
        port: Int,
        autoConfigUrl: String?,
    ): String? {
        if (!host.isNullOrBlank()) return if (port > 0) "$host:$port" else host
        val pac = autoConfigUrl?.takeIf { it.isNotBlank() } ?: return null
        return try {
            URI(pac).host ?: pac
        } catch (_: URISyntaxException) {
            pac
        }
    }
}

/** Reads the three settings. Nothing leaves the phone. */
class TrafficReader(
    private val context: Context,
) {
    fun userCertificates(): List<String> =
        try {
            val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            TrafficRules
                .userCertificates(store.aliases().toList())
                .mapNotNull { alias ->
                    (store.getCertificate(alias) as? X509Certificate)
                        ?.subjectX500Principal
                        ?.getName(X500Principal.RFC2253)
                        ?.let(TrafficRules::certName)
                }.distinct()
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "certificates not readable: ${e.javaClass.simpleName}")
            emptyList()
        } catch (e: IOException) {
            Log.w(TAG, "certificates not readable: ${e.javaClass.simpleName}")
            emptyList()
        }

    /** Android 11+ "Wireless debugging". Not a public setting: unreadable → treated as off. */
    fun wirelessDebugging(): Boolean =
        try {
            Settings.Global.getInt(context.contentResolver, ADB_WIFI, 0) == 1
        } catch (e: SecurityException) {
            Log.w(TAG, "wireless debugging not readable: ${e.javaClass.simpleName}")
            false
        }

    /** Proxies on any network, and a phone-wide one (set by a work profile). */
    fun proxies(): List<String> {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return emptyList()

        @Suppress("DEPRECATION") // The only call that lists every network at once, Wi-Fi included under the VPN.
        val networks = cm.allNetworks
        val infos = listOfNotNull(cm.defaultProxy) + networks.mapNotNull { cm.getLinkProperties(it)?.httpProxy }
        return infos.mapNotNull { TrafficRules.proxy(it.host, it.port, it.pacFileUrl?.toString()) }.distinct()
    }

    private companion object {
        const val TAG = "TrafficCheck"
        const val ADB_WIFI = "adb_wifi_enabled"
    }
}
