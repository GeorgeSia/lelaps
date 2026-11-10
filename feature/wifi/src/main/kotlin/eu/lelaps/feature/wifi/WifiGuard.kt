package eu.lelaps.feature.wifi

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Wi-Fi security as far as Android lets us know it. */
enum class WifiSecurity { NONE_CONNECTED, SECURED, OPEN, UNKNOWN }

/** Pure decision, easy to test: Android security type codes → our level. */
object WifiRules {
    /** WifiInfo.SECURITY_TYPE_OPEN = 0, OWE ("Enhanced Open", encrypted) = 6, UNKNOWN = -1. */
    fun fromSecurityType(type: Int): WifiSecurity =
        when (type) {
            0 -> WifiSecurity.OPEN
            -1 -> WifiSecurity.UNKNOWN
            else -> WifiSecurity.SECURED
        }

    /** Scan result capabilities like "[WPA2-PSK-CCMP][ESS]". Open networks only have [ESS] or [IBSS]. */
    fun fromCapabilities(capabilities: String): WifiSecurity {
        val c = capabilities.uppercase()
        val secured = listOf("WEP", "WPA", "PSK", "SAE", "EAP", "OWE").any { it in c }
        return if (secured) WifiSecurity.SECURED else WifiSecurity.OPEN
    }
}

/** plan F4: warn on Wi-Fi without a password. */
@Singleton
class WifiGuard
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val notifier: AlertNotifier,
        private val settings: SettingsRepository,
        private val events: EventDao,
        private val clock: Clock,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val state = MutableStateFlow(WifiSecurity.NONE_CONNECTED)
        val security: StateFlow<WifiSecurity> = state.asStateFlow()
        private var lastAlertNetwork: Network? = null
        private var lastAlertAt = 0L

        fun attach(app: Application) {
            val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            val callback =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                        override fun onCapabilitiesChanged(
                            network: Network,
                            caps: NetworkCapabilities,
                        ) = onWifi(network, caps)

                        override fun onLost(network: Network) = onWifiLost()
                    }
                } else {
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onCapabilitiesChanged(
                            network: Network,
                            caps: NetworkCapabilities,
                        ) = onWifi(network, caps)

                        override fun onLost(network: Network) = onWifiLost()
                    }
                }
            cm.registerNetworkCallback(request, callback)
        }

        private fun onWifiLost() {
            state.value = WifiSecurity.NONE_CONNECTED
            notifier.cancel(ALERT_KEY)
        }

        private fun onWifi(
            network: Network,
            caps: NetworkCapabilities,
        ) {
            val security = detect(caps)
            state.value = security
            if (security != WifiSecurity.OPEN) {
                notifier.cancel(ALERT_KEY)
                return
            }
            val now = clock.nowMillis()
            if (network == lastAlertNetwork && now - lastAlertAt < REPEAT_MS) return
            lastAlertNetwork = network
            lastAlertAt = now
            scope.launch {
                if (!settings.current().wifiWarning) return@launch
                events.insert(
                    ProtectionEvent(
                        timeMillis = now,
                        kind = EventKind.WIFI,
                        level = RiskLevel.CAUTION,
                        reasons = listOf(ReasonCode.WIFI_OPEN),
                        action = UserAction.USE_TRUSTED_WIFI,
                        subject = "wifi",
                    ),
                )
                notifier.show(
                    Alert(
                        key = ALERT_KEY,
                        level = RiskLevel.CAUTION,
                        title = context.getString(R.string.wifi_alert_title),
                        text = context.getString(R.string.wifi_alert_text),
                    ),
                )
            }
        }

        private fun detect(caps: NetworkCapabilities): WifiSecurity {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val info = caps.transportInfo as? WifiInfo ?: return WifiSecurity.UNKNOWN
                return WifiRules.fromSecurityType(info.currentSecurityType)
            }
            return detectFromScan()
        }

        /** Android 10–11: only possible with location permission (development-steps §1). */
        @Suppress("DEPRECATION")
        private fun detectFromScan(): WifiSecurity {
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            if (!granted) return WifiSecurity.UNKNOWN
            val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return WifiSecurity.UNKNOWN
            val bssid = wm.connectionInfo?.bssid ?: return WifiSecurity.UNKNOWN
            val match: ScanResult = wm.scanResults.firstOrNull { it.BSSID == bssid } ?: return WifiSecurity.UNKNOWN
            return WifiRules.fromCapabilities(match.capabilities)
        }

        private companion object {
            const val ALERT_KEY = "wifi-open"
            const val REPEAT_MS = 6 * 60 * 60 * 1000L
        }
    }

class WifiComponent(
    private val guard: WifiGuard,
    private val settings: SettingsRepository,
) : ProtectionComponent {
    override val order = 60
    override val title = R.string.wifi_component_title

    override val status: Flow<ComponentStatus> =
        combine(guard.security, settings.settings.map { it.wifiWarning }) { sec, on ->
            when {
                !on -> ComponentStatus(RiskLevel.CAUTION, R.string.wifi_status_off)
                sec == WifiSecurity.OPEN -> ComponentStatus(RiskLevel.CAUTION, R.string.wifi_status_open)
                else -> ComponentStatus(RiskLevel.SAFE, R.string.wifi_status_ok)
            }
        }
}
