package eu.lelaps.feature.dns.service

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertAction
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.SafeLabel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.DomainStatDao
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.db.count
import eu.lelaps.core.lists.BlockCategory
import eu.lelaps.core.ui.DeepLink
import eu.lelaps.feature.dns.R
import eu.lelaps.feature.dns.engine.Decision
import eu.lelaps.feature.dns.engine.FilterEvent
import eu.lelaps.feature.dns.engine.FilterListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns filter events into the privacy report (F3) and danger alerts.
 * Counts are kept in memory and written to the database in batches (battery).
 */
@Singleton
class DnsEventRecorder
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val stats: DomainStatDao,
        private val events: EventDao,
        private val notifier: AlertNotifier,
        private val clock: Clock,
    ) : FilterListener {
        private data class Key(
            val day: Int,
            val pkg: String,
            val domain: String,
            val category: DomainCategory,
        )

        private val pending = ConcurrentHashMap<Key, Int>()
        private val rows = StatRows()

        // Security check L1: per list entry, so a web page cannot raise one alert per random sub-name.
        private val threatGate = AlertGate(everyMs = ALERT_EVERY_MS, maxPerHour = THREAT_ALERTS_PER_HOUR)
        private val heldGate = AlertGate(everyMs = HELD_ALERT_EVERY_MS, maxPerHour = HELD_ALERTS_PER_HOUR)
        private val spywareGate = AlertGate()
        private val packageCache = ConcurrentHashMap<Int, String>()

        @Volatile var scope: CoroutineScope? = null

        override fun onEvent(event: FilterEvent) {
            val category =
                when {
                    event.appBlocked -> DomainCategory.APP_BLOCKED
                    event.category == BlockCategory.SPYWARE -> DomainCategory.SPYWARE
                    event.category == BlockCategory.TRACKER -> DomainCategory.TRACKER
                    event.category == BlockCategory.THREAT -> DomainCategory.SCAM
                    event.category == BlockCategory.HELD -> DomainCategory.SCAM
                    event.category == BlockCategory.CUSTOM -> DomainCategory.CUSTOM
                    event.category == BlockCategory.OWN_BLOCK -> DomainCategory.CUSTOM
                    else -> null
                } ?: return
            if (event.decision != Decision.BLOCKED && event.decision != Decision.WARNED) return
            val pkg = packageOf(event.uid)
            // One row per list entry (security check L1): "r1.tracker.com", "r2.tracker.com"… are one tracker.
            val key = Key(today(), pkg, event.entry ?: event.domain, category)
            if (rows.admit(key.day, key)) pending.merge(key, 1, Int::plus)
            if (event.category == BlockCategory.THREAT) alertThreat(event, pkg)
            if (event.category == BlockCategory.HELD) alertHeld(event, pkg)
            if (event.category == BlockCategory.SPYWARE) alertSpyware(event, pkg)
            if (pending.size > FLUSH_SIZE) scope?.launch { flush() }
        }

        suspend fun flush() {
            val snapshot = HashMap(pending)
            snapshot.keys.forEach { pending.remove(it) }
            snapshot.forEach { (k, n) -> stats.count(k.day, k.pkg, k.domain, k.category, n) }
        }

        private fun alertThreat(
            event: FilterEvent,
            pkg: String,
        ) {
            val now = clock.nowMillis()
            if (!threatGate.allow(event.entry ?: event.domain, now)) return
            val blocked = event.decision == Decision.BLOCKED
            scope?.launch {
                events.insert(
                    ProtectionEvent(
                        timeMillis = now,
                        kind = EventKind.WEB,
                        level = RiskLevel.DANGER,
                        reasons = listOf(ReasonCode.LINK_ON_BLOCKLIST),
                        action = UserAction.DO_NOT_TAP_LINK,
                        subject = event.domain,
                        packageName = pkg,
                    ),
                )
            }
            notifier.show(
                Alert(
                    key = "web-threat",
                    level = RiskLevel.DANGER,
                    title =
                        context.getString(
                            if (blocked) R.string.dns_alert_blocked_title else R.string.dns_alert_warn_title,
                        ),
                    text = context.getString(R.string.dns_alert_text, event.domain),
                ),
            )
            Log.i(TAG, "threat ${if (blocked) "blocked" else "warned"}")
        }

        /**
         * Phase 32: an app tried to reach a known spyware server. Blocked; one alert per app and server a day.
         * "Tried", not "infected": a link preview of a message can cause the same lookup.
         */
        private fun alertSpyware(
            event: FilterEvent,
            pkg: String,
        ) {
            val now = clock.nowMillis()
            // One server = one list entry: spyware often asks for random sub-names of the same server.
            // The entry is also what people see: the full name can be chosen by a web page.
            val server = event.entry ?: event.domain
            if (!spywareGate.allow("$pkg|$server", now)) return
            scope?.launch {
                events.insert(
                    ProtectionEvent(
                        timeMillis = now,
                        kind = EventKind.WEB,
                        level = RiskLevel.DANGER,
                        reasons = listOf(ReasonCode.SPYWARE_SERVER),
                        action = UserAction.GET_HELP,
                        subject = server,
                        packageName = pkg,
                    ),
                )
            }
            val help = DeepLink.pendingIntent(context, DeepLink.SPYWARE_HELP)
            notifier.show(
                Alert(
                    key = "spyware",
                    level = RiskLevel.DANGER,
                    title = context.getString(R.string.spyware_alert_title),
                    text = context.getString(R.string.spyware_alert_text, SafeLabel.of(appLabel(pkg)), server),
                    contentIntent = help,
                    action = help?.let { AlertAction(context.getString(R.string.spyware_alert_action), it) },
                ),
            )
            Log.w(TAG, "known spyware server blocked")
        }

        /** The app's name for people; "a part of Android" when there is no app behind it. */
        private fun appLabel(pkg: String): String =
            try {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                context.getString(R.string.spyware_alert_android_part)
            }

        /** Phase 30: a link from a dangerous message was tapped; the site stays stopped unless "Open anyway". */
        private fun alertHeld(
            event: FilterEvent,
            pkg: String,
        ) {
            val now = clock.nowMillis()
            if (!heldGate.allow(event.entry ?: event.domain, now)) return
            scope?.launch {
                events.insert(
                    ProtectionEvent(
                        timeMillis = now,
                        kind = EventKind.WEB,
                        level = RiskLevel.DANGER,
                        reasons = listOf(ReasonCode.LINK_ON_BLOCKLIST),
                        action = UserAction.DO_NOT_TAP_LINK,
                        subject = event.domain,
                        packageName = pkg,
                    ),
                )
            }
            notifier.show(
                Alert(
                    key = HeldLinkReceiver.NOTICE_KEY,
                    level = RiskLevel.DANGER,
                    title = context.getString(R.string.held_alert_title),
                    text = context.getString(R.string.held_alert_text, event.domain),
                    action =
                        AlertAction(
                            context.getString(R.string.held_open_anyway),
                            HeldLinkReceiver.release(context, event.domain),
                            needsUnlock = true,
                        ),
                ),
            )
            Log.w(TAG, "stopped a site from a dangerous message")
        }

        private fun packageOf(uid: Int?): String {
            if (uid == null || uid < 0) return UNKNOWN
            return packageCache.getOrPut(uid) {
                context.packageManager.getPackagesForUid(uid)?.firstOrNull() ?: systemName(uid)
            }
        }

        private fun systemName(uid: Int): String =
            try {
                context.packageManager.getNameForUid(uid) ?: UNKNOWN
            } catch (_: PackageManager.NameNotFoundException) {
                UNKNOWN
            }

        private fun today(): Int =
            DAY.format(Instant.ofEpochMilli(clock.nowMillis()).atZone(ZoneId.systemDefault())).toInt()

        companion object {
            const val UNKNOWN = "unknown"
            private const val TAG = "DnsEvents"
            private const val FLUSH_SIZE = 200
            private const val ALERT_EVERY_MS = 60 * 60 * 1000L
            private const val HELD_ALERT_EVERY_MS = 60 * 1000L
            private const val THREAT_ALERTS_PER_HOUR = 5
            private const val HELD_ALERTS_PER_HOUR = 10
            private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd")
        }
    }
