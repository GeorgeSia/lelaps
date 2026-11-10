package eu.lelaps.feature.dns.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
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
    fun hasConsent(context: Context): Boolean = VpnService.prepare(context) == null

    /** True if a VPN network is active and it is not ours. */
    fun otherVpnActive(
        context: Context,
        ourRunning: Boolean,
    ): Boolean {
        if (ourRunning) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return cm.allNetworks.any {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ==
                true
        }
    }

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
