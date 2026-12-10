package eu.lelaps.feature.dns.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class DnsStatus {
    /** User turned website protection off. */
    OFF,

    /** VPN consent not given yet. */
    NEEDS_PERMISSION,
    RUNNING,

    /** "Pause 5 min" from the Quick Settings tile. */
    PAUSED,

    /** Another VPN app holds the VPN slot (plan §6). */
    OTHER_VPN,

    /** Private DNS "strict" may skip our filter. */
    PRIVATE_DNS,

    /** The network has internet but blocks every encrypted lookup route (Phase 25). */
    NETWORK_BLOCKS,
    STOPPED,
}

@Singleton
class DnsStatusHolder
    @Inject
    constructor() {
        private val state = MutableStateFlow(DnsStatus.STOPPED)
        val status: StateFlow<DnsStatus> = state.asStateFlow()

        fun set(status: DnsStatus) {
            state.value = status
        }
    }

object VpnChecks {
    /**
     * Careful: `VpnService.prepare` is not a pure check. If the user allowed Lelaps before, it silently
     * switches the VPN slot to Lelaps and stops any other VPN app (QA B21). Call it only after [otherVpnActive]
     * said no, or when the user tapped "Turn on".
     */
    fun hasConsent(context: Context): Boolean = VpnService.prepare(context) == null

    /**
     * True if a VPN network is up that another app owns. Android 11+: our own network reports our uid as owner.
     * Android 10 has no owner; only one VPN can be up, so it is ours exactly when our filter runs.
     */
    fun otherVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val me = Process.myUid()
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { n ->
            val caps = cm.getNetworkCapabilities(n)
            caps != null &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) caps.ownerUid != me else !LelapsVpnService.running
        }
    }

    /** Automatic-start decision without ever taking the slot from another VPN app. */
    fun autoStart(
        context: Context,
        enabled: Boolean,
    ): AutoStart.Decision {
        val revokedAt = prefs(context).getLong(KEY_REVOKED_AT, 0L)
        val just = AutoStart.justRevoked(revokedAt, System.currentTimeMillis())
        return AutoStart.decide(enabled, otherVpnActive(context), just) { hasConsent(context) }
    }

    /** Called from VpnService.onRevoke: another app (or the user in system settings) took the slot. */
    fun markRevoked(context: Context) {
        prefs(context).edit().putLong(KEY_REVOKED_AT, System.currentTimeMillis()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("vpn_checks", Context.MODE_PRIVATE)

    private const val KEY_REVOKED_AT = "revoked_at"

    /** Private DNS set to a fixed host name ("strict" mode). */
    fun privateDnsStrict(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false

        @Suppress("DEPRECATION")
        val underlying =
            cm.allNetworks.firstOrNull {
                val caps = cm.getNetworkCapabilities(it)
                caps != null &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } ?: return false
        return cm.getLinkProperties(underlying)?.privateDnsServerName != null
    }
}
