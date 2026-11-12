package eu.lelaps.feature.wifi

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.os.Build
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
    private const val REPEAT_MS = 6 * 60 * 60 * 1000L

    /**
     * QA F3: one open-Wi-Fi alert per 6 hours. Reconnects get a new connection object, so we cannot use it.
     * A different Wi-Fi alerts at once only when both names are known (Android hides them without location access).
     */
    fun shouldAlert(
        identity: String?,
        lastIdentity: String?,
        lastAt: Long,
        now: Long,
    ): Boolean =
        when {
            lastAt <= 0L || now - lastAt >= REPEAT_MS -> true
            identity != null && lastIdentity != null && identity != lastIdentity -> true
            else -> false
        }

    /** Fingerprint of the Wi-Fi name, kept only on the phone; null when Android hides the name. */
    fun identity(ssid: String?): String? {
        if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") return null
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(ssid.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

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
        private val prefs by lazy { context.getSharedPreferences("wifi_guard", Context.MODE_PRIVATE) }

        fun attach(app: Application) {
            val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            val callback =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                        override fun onCapabilitiesChanged(
                            network: Network,
                            caps: NetworkCapabilities,
                        ) = onWifi(caps)

                        override fun onLost(network: Network) = onWifiLost()
                    }
                } else {
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onCapabilitiesChanged(
                            network: Network,
                            caps: NetworkCapabilities,
                        ) = onWifi(caps)

                        override fun onLost(network: Network) = onWifiLost()
                    }
                }
            cm.registerNetworkCallback(request, callback)
        }

        private fun onWifiLost() {
            state.value = WifiSecurity.NONE_CONNECTED
            notifier.cancel(ALERT_KEY)
        }

        private fun onWifi(caps: NetworkCapabilities) {
            val security = detect(caps)
            state.value = security
            if (security != WifiSecurity.OPEN) {
                notifier.cancel(ALERT_KEY)
                return
            }
            val now = clock.nowMillis()

            @Suppress("DEPRECATION") // SSID is only readable with location access; null otherwise
            val identity = WifiRules.identity((caps.transportInfo as? WifiInfo)?.ssid)
            val lastAt = prefs.getLong(KEY_LAST_AT, 0L)
            if (!WifiRules.shouldAlert(identity, prefs.getString(KEY_LAST_ID, null), lastAt, now)) return
            prefs.edit().putLong(KEY_LAST_AT, now).putString(KEY_LAST_ID, identity).apply()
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
            // Android 10-11 shows the security type only with location access, which Lelaps does not ask for.
            return WifiSecurity.UNKNOWN
        }

        private companion object {
            const val ALERT_KEY = "wifi-open"
            const val KEY_LAST_AT = "last_alert_at"
            const val KEY_LAST_ID = "last_alert_id"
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
