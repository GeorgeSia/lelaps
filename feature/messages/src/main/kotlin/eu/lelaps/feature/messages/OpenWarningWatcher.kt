package eu.lelaps.feature.messages

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.settings.DangerMemory
import eu.lelaps.core.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 30: watches which app is in front while a dangerous-message warning is waiting, and shows the red banner
 * when the app that got the message opens. Android lets an app see which app is in front (usage access), not which
 * message is open. Runs only while a warning waits and the screen is on; needs usage access and "Display over other
 * apps" (asked for the bank-call warning). Without them the Lelaps notification still warns.
 */
@Singleton
class OpenWarningWatcher
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val clock: Clock,
    ) {
        private var job: Job? = null
        private val rule = BannerRule()

        fun start(scope: CoroutineScope) {
            if (job?.isActive == true) return
            job = scope.launch { watch() }
        }

        fun stop() {
            job?.cancel()
            job = null
            MessageBanner.hide(context)
        }

        private suspend fun CoroutineScope.watch() {
            var since = clock.nowMillis() - LOOK_BACK_MS
            var front: String? = null
            while (isActive) {
                settings.settings.first { s -> s.openWarnings.any { it.until > clock.nowMillis() } }
                val now = clock.nowMillis()
                if (!allowed() || !screenOn()) {
                    since = now - LOOK_BACK_MS
                    delay(IDLE_MS)
                    continue
                }
                front = foreground(maxOf(since, now - LOOK_BACK_MS), now) ?: front
                since = now
                when (val step = rule.step(front, settings.current().openWarnings, now)) {
                    is BannerRule.Step.Show ->
                        MessageBanner.show(context, step.warnings.map { it.sender }) { ok(step.warnings.map { it.id }) }
                    BannerRule.Step.Hide -> MessageBanner.hide(context)
                    BannerRule.Step.None -> Unit
                }
                delay(POLL_MS)
            }
        }

        private fun ok(ids: List<Long>) {
            rule.closed()
            job?.let { CoroutineScope(it).launch { settings.update { s -> DangerMemory.seen(s, ids) } } }
        }

        /** Last app that came to the front between [from] and [to], or null if none did. */
        private fun foreground(
            from: Long,
            to: Long,
        ): String? {
            val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val events = usage.queryEvents(from, to) ?: return null
            val e = UsageEvents.Event()
            var last: String? = null
            while (events.getNextEvent(e)) {
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName
            }
            return last
        }

        private fun screenOn() = context.getSystemService(PowerManager::class.java)?.isInteractive != false

        private fun allowed(): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
            val mode =
                try {
                    ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
                } catch (e: SecurityException) {
                    Log.w(TAG, "usage access check failed", e)
                    return false
                }
            return mode == AppOpsManager.MODE_ALLOWED
        }

        private companion object {
            const val TAG = "OpenWarning"
            const val POLL_MS = 1_000L
            const val IDLE_MS = 5_000L
            const val LOOK_BACK_MS = 30 * 60 * 1000L
        }
    }
