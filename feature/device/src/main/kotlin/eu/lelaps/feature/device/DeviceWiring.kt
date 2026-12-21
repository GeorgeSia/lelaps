package eu.lelaps.feature.device

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.Module
import dagger.Provides
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertAction
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.SafeLabel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.settings.AppResponse
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.ui.DeepLink
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.core.ui.status.pollingStatus
import eu.lelaps.core.ui.text.textRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

internal fun malwareList(context: Context): HashSetFile? =
    File(context.filesDir, "lists/apk-malware.bin").takeIf { it.isFile }?.let {
        try {
            HashSetFile.open(it)
        } catch (_: IOException) {
            null
        }
    }

/** Which apps to alert about: once per app and level while it stays risky (a higher level alerts again). */
object AlertBook {
    fun key(
        packageName: String,
        level: RiskLevel,
    ): String = "$packageName|$level"

    fun packageOf(key: String): String = key.substringBefore('|')

    /** Older versions stored the name alone, and only for red apps. */
    fun migrate(stored: Set<String>): Set<String> =
        stored.mapTo(HashSet()) { if ('|' in it) it else key(it, RiskLevel.DANGER) }

    data class Changes(
        /** Dangerous now and not alerted before. */
        val fresh: Set<String>,
        /** Alerted before but no longer dangerous. */
        val cleared: Set<String>,
        /** New "already alerted" set to store. */
        val alerted: Set<String>,
    )

    fun update(
        alertedBefore: Set<String>,
        dangerNow: Set<String>,
    ): Changes = Changes(dangerNow - alertedBefore, alertedBefore - dangerNow, dangerNow)
}

/** Daily scan + scan on new installs (plan F14, F15). Alerts once per risky app. */
@HiltWorker
class AppScanWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val notifier: AlertNotifier,
        private val settings: SettingsRepository,
        private val events: EventDao,
        private val clock: Clock,
        private val checker: AppChecker,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val ctx = applicationContext
            val prefs = ctx.getSharedPreferences("app_scan", Context.MODE_PRIVATE)
            val alerted = AlertBook.migrate(prefs.getStringSet(KEY_ALERTED, emptySet()).orEmpty())
            // Danger, and every app on a spyware list that the owner has not trusted (Phase 32).
            val risky =
                checker.audit().filter {
                    it.verdict.level == RiskLevel.DANGER ||
                        it.spy != SpyMatch.NONE &&
                        it.verdict.level != RiskLevel.SAFE
                }
            val book = AlertBook.update(alerted, risky.map { AlertBook.key(it.packageName, it.verdict.level) }.toSet())
            // Apps that are no longer dangerous (trusted, fixed, removed): clear their old alert.
            // (A level change clears the old alert first; the new one below has the same key.)
            book.cleared.forEach { notifier.cancel("app-" + AlertBook.packageOf(it)) }
            val guide = settings.current().responses.riskyApp == AppResponse.ALERT_AND_UNINSTALL_GUIDE
            risky.filter { AlertBook.key(it.packageName, it.verdict.level) in book.fresh }.forEach { app ->
                events.insert(
                    ProtectionEvent(
                        timeMillis = clock.nowMillis(),
                        kind = EventKind.APP,
                        level = app.verdict.level,
                        reasons = app.verdict.reasons,
                        action = app.verdict.action,
                        subject = app.label,
                        packageName = app.packageName,
                    ),
                )
                val reason = app.verdict.reasons.firstOrNull()?.let { ctx.getString(it.textRes()) }.orEmpty()
                val remove =
                    PendingIntent.getActivity(
                        ctx,
                        app.packageName.hashCode(),
                        Intent(
                            Intent.ACTION_DELETE,
                            Uri.parse("package:${app.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                val help = app.helpRoute()?.let { DeepLink.pendingIntent(ctx, it) }
                val helpFirst = help != null && app.verdict.action == UserAction.GET_HELP
                notifier.show(
                    Alert(
                        key = "app-" + app.packageName,
                        level = app.verdict.level,
                        title =
                            ctx.getString(
                                if (app.verdict.level ==
                                    RiskLevel.DANGER
                                ) {
                                    R.string.app_alert_title
                                } else {
                                    R.string.spy_app_check_title
                                },
                                SafeLabel.of(app.label),
                            ),
                        text =
                            reason + " " +
                                ctx.getString(if (helpFirst) R.string.spy_app_alert_text else R.string.app_alert_text),
                        contentIntent = help,
                        action =
                            when {
                                helpFirst -> AlertAction(ctx.getString(R.string.spy_what_to_do), help!!)
                                guide -> AlertAction(ctx.getString(R.string.app_alert_remove), remove)
                                else -> null
                            },
                    ),
                )
            }
            prefs.edit().putStringSet(KEY_ALERTED, book.alerted).apply()
            return Result.success()
        }

        companion object {
            private const val KEY_ALERTED = "alerted"
            private const val NAME = "app-scan"
            private const val NOW_NAME = "app-scan-now"

            fun schedule(context: Context) {
                WorkManager
                    .getInstance(context)
                    .enqueueUniquePeriodicWork(
                        NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        PeriodicWorkRequestBuilder<AppScanWorker>(1, TimeUnit.DAYS).build(),
                    )
            }

            fun runNow(context: Context) {
                // One pending scan is enough when several changes arrive at once.
                WorkManager
                    .getInstance(context)
                    .enqueueUniqueWork(
                        NOW_NAME,
                        ExistingWorkPolicy.REPLACE,
                        OneTimeWorkRequestBuilder<AppScanWorker>().build(),
                    )
            }
        }
    }

/** Starts monitors and app scans. */
@Singleton
class DeviceStartup
    @javax.inject.Inject
    constructor(
        private val monitor: PhoneMonitor,
    ) {
        fun attach(app: Application) {
            monitor.attach(app)
            AppScanWorker.schedule(app)
            // New apps: scan right away (dynamic receiver; the process is kept alive by website protection).
            val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
            ContextCompat.registerReceiver(
                app,
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) = AppScanWorker.runNow(context)
                },
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            // QA G3: scam apps get accessibility *after* install. Check again as soon as it is switched on,
            // instead of waiting for the daily scan.
            app.contentResolver.registerContentObserver(
                android.provider.Settings.Secure
                    .getUriFor(android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                false,
                object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = AppScanWorker.runNow(app)
                },
            )
        }
    }

class PhoneStateStep(
    private val monitor: PhoneMonitor,
) : SetupStep {
    override val id = "phone_state"
    override val order = 40
    override val title = R.string.step_phone_title
    override val body = R.string.step_phone_body

    override fun isDone(context: Context): Boolean {
        val done = PhoneAccess.phoneState(context)
        if (done) monitor.attach(context.applicationContext as Application)
        return done
    }

    override fun start(activity: Activity) {
        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_PHONE_STATE) ||
            !activity.getSharedPreferences("setup", Context.MODE_PRIVATE).getBoolean(ASKED, false)
        ) {
            activity.getSharedPreferences("setup", Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST)
        } else {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")),
            )
        }
    }

    private companion object {
        const val REQUEST = 4401
        const val ASKED = "phone_asked"
    }
}

class UsageAccessStep : SetupStep {
    override val id = "usage"
    override val order = 41
    override val title = R.string.step_usage_title
    override val body = R.string.step_usage_body

    override fun isDone(context: Context) = PhoneAccess.usage(context)

    override fun start(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }
}

/** Optional: lets the bank warning appear over the bank app instead of as a notification. */
class OverlayStep : SetupStep {
    override val id = "overlay"
    override val order = 42
    override val title = R.string.step_overlay_title
    override val body = R.string.step_overlay_body

    override fun isDone(context: Context) = BankOverlay.allowed(context)

    override fun start(activity: Activity) {
        activity.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${activity.packageName}")),
        )
    }
}

class PhoneHealthComponent(
    private val context: Context,
) : ProtectionComponent {
    override val order = 40
    override val title = R.string.health_component_title
    override val route = DEVICE_ROUTE

    override val status: Flow<ComponentStatus> =
        pollingStatus(everyMs = 30_000) {
            val items = HealthChecker(context).run()
            val worst = items.maxOf { it.level.ordinal }.let { RiskLevel.entries[it] }
            when (worst) {
                RiskLevel.SAFE -> ComponentStatus(RiskLevel.SAFE, R.string.health_status_ok)
                else -> ComponentStatus(worst, R.string.health_status_fix, findings = HealthFindings.from(items))
            }
        }
}

class AppCheckComponent(
    private val checker: AppChecker,
) : ProtectionComponent {
    override val order = 50
    override val title = R.string.apps_component_title
    override val route = DEVICE_ROUTE

    @OptIn(ExperimentalCoroutinesApi::class)
    override val status: Flow<ComponentStatus> =
        checker.trustChanges
            .flatMapLatest {
                flow {
                    while (true) {
                        emit(statusOf(checker.audit()))
                        delay(POLL_MS)
                    }
                }
            }.distinctUntilChangedBy { it.key }

    private fun statusOf(apps: List<AuditedApp>): ComponentStatus {
        val worst = apps.maxOfOrNull { it.verdict.level.ordinal }?.let { RiskLevel.entries[it] } ?: RiskLevel.SAFE
        val findings = AppFindings.from(apps) { app -> checker.trust(app.packageName, app.signer) }
        return when (worst) {
            RiskLevel.SAFE -> ComponentStatus(RiskLevel.SAFE, R.string.apps_status_ok)
            RiskLevel.CAUTION -> ComponentStatus(RiskLevel.CAUTION, R.string.apps_status_caution, findings = findings)
            RiskLevel.DANGER -> ComponentStatus(RiskLevel.DANGER, R.string.apps_status_danger, findings = findings)
        }
    }

    private companion object {
        const val POLL_MS = 60_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DeviceModule {
    @Provides
    @IntoSet
    fun phoneStep(monitor: PhoneMonitor): SetupStep = PhoneStateStep(monitor)

    @Provides
    @IntoSet
    fun usageStep(): SetupStep = UsageAccessStep()

    @Provides
    @IntoSet
    fun overlayStep(): SetupStep = OverlayStep()

    @Provides
    @IntoSet
    fun batteryStep(): SetupStep = BatteryStep()

    @Provides
    @IntoSet
    fun health(
        @ApplicationContext context: Context,
    ): ProtectionComponent = PhoneHealthComponent(context)

    @Provides
    @IntoSet
    fun apps(checker: AppChecker): ProtectionComponent = AppCheckComponent(checker)

    @Provides
    @IntoSet
    fun keyboard(
        @ApplicationContext context: Context,
        settings: SettingsRepository,
        checker: AppChecker,
    ): ProtectionComponent = KeyboardComponent(context, settings, checker)
}
