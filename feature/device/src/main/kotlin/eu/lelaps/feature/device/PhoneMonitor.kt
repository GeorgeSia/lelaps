package eu.lelaps.feature.device

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/** Which apps count as banking apps (plan F13). Pack list first, then name rules. */
object BankApps {
    private val nameRule = Regex("(?i)(bank|banking|τράπεζ|τραπεζ|winbank|revolut|viva ?wallet|paypal|n26|wise)")

    fun isBank(
        packageName: String,
        label: String,
        packList: List<String>,
    ): Boolean = packageName in packList || nameRule.containsMatchIn(label) || nameRule.containsMatchIn(packageName)
}

object PhoneAccess {
    fun phoneState(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun usage(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }
}

/**
 * plan F13 (bank app during a call) + F16 (SIM change, long signal loss).
 * Runs while the app process lives (the website-protection service keeps it alive).
 */
@Singleton
class PhoneMonitor
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val notifier: AlertNotifier,
        private val settings: SettingsRepository,
        private val rules: RulesProvider,
        private val events: EventDao,
        private val clock: Clock,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private var bankWatch: Job? = null
        private var signalWatch: Job? = null
        private var started = false
        private var audioStarted = false

        // Two independent "in a call" signals (QA D12): phone state (default SIM only) and audio mode.
        @Volatile private var telephonyActive = false

        @Volatile private var audioMode = 0
        private val prefs by lazy { context.getSharedPreferences("phone_monitor", Context.MODE_PRIVATE) }

        /** Safe to call many times; starts listening once the permission is there. */
        fun attach(app: Application) {
            attachAudio(app)
            if (started || !PhoneAccess.phoneState(app)) return
            started = true
            val tm = app.getSystemService(TelephonyManager::class.java) ?: return
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    tm.registerTelephonyCallback(Executors.newSingleThreadExecutor(), Callback())
                } else {
                    @Suppress("DEPRECATION")
                    tm.listen(
                        OldListener(),
                        PhoneStateListener.LISTEN_CALL_STATE or PhoneStateListener.LISTEN_SERVICE_STATE,
                    )
                }
                val simListener =
                    object : SubscriptionManager.OnSubscriptionsChangedListener() {
                        override fun onSubscriptionsChanged() = checkSim()
                    }
                val sm = app.getSystemService(SubscriptionManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    sm?.addOnSubscriptionsChangedListener(ContextCompat.getMainExecutor(app), simListener)
                } else {
                    // Android 10: the old method calls back on the main thread (this is called from the main thread).
                    @Suppress("DEPRECATION")
                    sm?.addOnSubscriptionsChangedListener(simListener)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "phone state not allowed", e)
                started = false
            }
        }

        @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
        private inner class Callback :
            TelephonyCallback(),
            TelephonyCallback.CallStateListener,
            TelephonyCallback.ServiceStateListener {
            override fun onCallStateChanged(state: Int) = onCall(state)

            override fun onServiceStateChanged(serviceState: ServiceState) = onService(serviceState.state)
        }

        @Suppress("DEPRECATION")
        private inner class OldListener : PhoneStateListener() {
            @Deprecated("Android 10-11 only")
            override fun onCallStateChanged(
                state: Int,
                phoneNumber: String?,
            ) = onCall(state)

            @Deprecated("Android 10-11 only")
            override fun onServiceStateChanged(serviceState: ServiceState?) =
                onService(
                    serviceState?.state ?: ServiceState.STATE_IN_SERVICE,
                )
        }

        /** Audio mode is set for every call (any SIM, WhatsApp, Viber…) and needs no permission. Android 12+. */
        private fun attachAudio(app: Application) {
            if (audioStarted || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            val audio = app.getSystemService(android.media.AudioManager::class.java) ?: return
            audioStarted = true
            audioMode = audio.mode
            audio.addOnModeChangedListener(Executors.newSingleThreadExecutor()) { mode ->
                audioMode = mode
                updateCall()
            }
        }

        private fun onCall(state: Int) {
            telephonyActive = state != TelephonyManager.CALL_STATE_IDLE
            updateCall()
        }

        @Synchronized
        private fun updateCall() {
            if (!CallRules.inCall(telephonyActive, audioMode)) {
                bankWatch?.cancel()
                bankWatch = null
                return
            }
            if (bankWatch != null || !PhoneAccess.usage(context)) return
            bankWatch =
                scope.launch {
                    if (!settings.current().bankCallWarning) return@launch
                    val usm = context.getSystemService(UsageStatsManager::class.java) ?: return@launch
                    val bankList = rules.current().region?.bankApps.orEmpty()
                    var since = clock.nowMillis() - LOOK_BACK_MS
                    var warned = false
                    while (isActive && !warned) {
                        val now = clock.nowMillis()
                        val ev = usm.queryEvents(since, now)
                        val e = UsageEvents.Event()
                        while (ev.hasNextEvent()) {
                            ev.getNextEvent(e)
                            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && isBank(e.packageName, bankList)) {
                                warnBank()
                                warned = true
                                break
                            }
                        }
                        since = now
                        delay(POLL_MS)
                    }
                }
        }

        private fun isBank(
            pkg: String,
            list: List<String>,
        ): Boolean {
            if (pkg == context.packageName) return false
            val label =
                try {
                    context.packageManager.getApplicationLabel(
                        context.packageManager.getApplicationInfo(pkg, 0),
                    ).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    return false
                }
            return BankApps.isBank(pkg, label, list)
        }

        private suspend fun warnBank() {
            record(EventKind.DEVICE, RiskLevel.DANGER, ReasonCode.BANK_APP_DURING_CALL, UserAction.HANG_UP)
            // User design: a question over the bank app. Without "Display over other apps": a notification.
            if (BankOverlay.allowed(context)) {
                BankOverlay.show(context)
                return
            }
            notifier.show(
                Alert(
                    key = "bank-call",
                    level = RiskLevel.DANGER,
                    title = context.getString(R.string.bank_alert_title),
                    text = context.getString(R.string.bank_alert_text),
                ),
            )
        }

        private fun onService(state: Int) {
            if (state == ServiceState.STATE_IN_SERVICE || state == ServiceState.STATE_POWER_OFF || airplane()) {
                signalWatch?.cancel()
                signalWatch = null
                return
            }
            if (signalWatch != null) return
            signalWatch =
                scope.launch {
                    delay(SIGNAL_LOSS_MS)
                    if (!settings.current().simSwapAlert || airplane()) return@launch
                    record(EventKind.SIM, RiskLevel.DANGER, ReasonCode.SIGNAL_LOST, UserAction.CALL_YOUR_BANK)
                    notifier.show(
                        Alert(
                            key = "signal",
                            level = RiskLevel.DANGER,
                            title = context.getString(R.string.signal_alert_title),
                            text = context.getString(R.string.signal_alert_text),
                        ),
                    )
                }
        }

        private fun airplane() =
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

        /** SIM change: subscription IDs + operator codes differ from last time (plan F16). */
        private fun checkSim() {
            val sm = context.getSystemService(SubscriptionManager::class.java) ?: return
            val now =
                try {
                    sm.activeSubscriptionInfoList
                        .orEmpty()
                        .map { "${it.subscriptionId}:${it.mccString}${it.mncString}" }
                        .sorted()
                        .joinToString(",")
                } catch (_: SecurityException) {
                    return
                }
            val before = prefs.getString(KEY_SIM, null)
            prefs.edit().putString(KEY_SIM, now).apply()
            if (before.isNullOrEmpty() || now.isEmpty() || before == now) return
            scope.launch {
                if (!settings.current().simSwapAlert) return@launch
                record(EventKind.SIM, RiskLevel.DANGER, ReasonCode.SIM_CHANGED, UserAction.CALL_YOUR_BANK)
                notifier.show(
                    Alert(
                        key = "sim",
                        level = RiskLevel.DANGER,
                        title = context.getString(R.string.sim_alert_title),
                        text = context.getString(R.string.sim_alert_text),
                    ),
                )
            }
        }

        private suspend fun record(
            kind: EventKind,
            level: RiskLevel,
            reason: ReasonCode,
            action: UserAction,
        ) {
            events.insert(
                ProtectionEvent(
                    timeMillis = clock.nowMillis(),
                    kind = kind,
                    level = level,
                    reasons = listOf(reason),
                    action = action,
                    subject = kind.name.lowercase(),
                ),
            )
        }

        private companion object {
            const val TAG = "PhoneMonitor"

            // Only while a call is on; each read covers about 1 s of the usage log (cheap).
            const val POLL_MS = 1_000L
            const val LOOK_BACK_MS = 5_000L
            const val SIGNAL_LOSS_MS = 15 * 60 * 1000L
            const val KEY_SIM = "sim_fingerprint"
        }
    }
