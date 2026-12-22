package eu.lelaps.feature.messages

import android.app.Notification
import android.app.PendingIntent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertAction
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.alerts.NotificationWatcher
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.SafeLabel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.db.SuspiciousMessage
import eu.lelaps.core.data.db.SuspiciousMessageDao
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.DangerMemory
import eu.lelaps.core.data.settings.MessageResponse
import eu.lelaps.core.data.settings.OpenWarning
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.link.MessageLinks
import eu.lelaps.core.ui.text.dialIntent
import eu.lelaps.core.ui.text.text
import eu.lelaps.core.ui.text.textRes
import eu.lelaps.feature.messages.trial.TrialLog
import eu.lelaps.feature.messages.trial.TrialRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Text of one message notification. */
data class NotificationText(
    val sender: String,
    val text: String,
)

/** Reads the newest message text from a notification (MessagingStyle, big text, or plain text). */
object NotificationTextReader {
    fun read(extras: Bundle): NotificationText? {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messages.isNullOrEmpty()) {
            val last = (messages.last() as? Bundle)
            val text = last?.getCharSequence("text")?.toString()
            val sender = last?.getCharSequence("sender")?.toString() ?: title
            if (!text.isNullOrBlank()) return NotificationText(sender, text)
        }
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = big ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (text.isNullOrBlank()) return null
        return NotificationText(title, text)
    }

    /**
     * Security check L7: a chat notification can show several messages of a conversation. Removing it for one
     * scam message also hid the others, so it is removed only when the scam message is all it shows.
     */
    fun onlyOneMessage(extras: Bundle): Boolean {
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        return messages == null || messages.size <= 1
    }
}

/**
 * plan F7: checks SMS, WhatsApp, Viber (and other messaging apps from the global pack) through their
 * notifications. No SMS permission. Message text stays on the phone.
 */
@AndroidEntryPoint
class MessageListenerService : NotificationListenerService() {
    @Inject lateinit var analyzer: MessageAnalyzer

    @Inject lateinit var rules: RulesProvider

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var notifier: AlertNotifier

    @Inject lateinit var suspicious: SuspiciousMessageDao

    @Inject lateinit var events: EventDao

    @Inject lateinit var clock: Clock

    @Inject lateinit var trial: TrialLog

    /** Other features that read notifications (Phase 29: calls from chosen people). */
    @Inject lateinit var watchers: Set<@JvmSuppressWildcards NotificationWatcher>

    @Inject lateinit var openWarnings: OpenWarningWatcher

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val seen = LinkedHashMap<String, Long>()

    override fun onListenerConnected() {
        watchers.forEach { w -> safely { w.onConnected() } }
        openWarnings.start(scope)
    }

    override fun onListenerDisconnected() {
        openWarnings.stop()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        watchers.forEach { w -> safely { w.onRemoved(sbn) } }
    }

    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (
            @Suppress("TooGenericExceptionCaught") e: RuntimeException,
        ) {
            Log.e(TAG, "notification watcher failed", e)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        watchers.forEach { w -> safely { w.onPosted(sbn) } }
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val message = NotificationTextReader.read(n.extras) ?: return
        val source =
            Source(
                category = n.category,
                chatLayout = n.extras.containsKey(Notification.EXTRA_MESSAGES),
                ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0,
                key = sbn.key,
                removable = NotificationTextReader.onlyOneMessage(n.extras),
            )
        val key = MessageKey.of(sbn.packageName, message.sender, message.text)
        synchronized(seen) {
            if (seen.containsKey(key)) return
            seen[key] = clock.nowMillis()
            if (seen.size > MAX_SEEN) seen.remove(seen.keys.first())
        }
        scope.launch {
            try {
                check(sbn.packageName, message, source)
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Throwable,
            ) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "message check failed", e)
            }
        }
    }

    private class Source(
        val category: String?,
        val chatLayout: Boolean,
        val ongoing: Boolean,
        val key: String,
        /** The notification shows only this message, so removing it hides nothing else. */
        val removable: Boolean,
    )

    private suspend fun check(
        pkg: String,
        message: NotificationText,
        source: Source,
    ) {
        val apps = rules.current().global?.messagingApps.orEmpty()
        if (!MessageSources.accept(pkg, apps, source.category, source.chatLayout, source.ongoing)) return
        val analysis = analyzer.analyze(message.text, sender = message.sender)
        val v = analysis.verdict
        if (settings.current().trialMode && TrialRules.isDebugBuild(this)) {
            // Trial (22.9): count only, no alert, no text, no sender, no app.
            val now = LocalDateTime.now()
            trial.record(
                day = now.format(DateTimeFormatter.BASIC_ISO_DATE).toInt(),
                time = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                channel = TrialRules.channelOf(pkg),
                level = v.level,
                reasons = v.reasons,
            )
            return
        }
        if (v.level == RiskLevel.SAFE) return
        Log.i(TAG, "message checked: ${v.level}")
        val now = clock.nowMillis()
        events.insert(
            ProtectionEvent(
                timeMillis = now,
                kind = EventKind.MESSAGE,
                level = v.level,
                reasons = v.reasons,
                action = v.action,
                subject = analysis.links.firstOrNull()?.url?.host ?: "message",
                packageName = pkg,
            ),
        )
        val s = settings.current()
        if (s.responses.riskyMessage == MessageResponse.MOVE_TO_LIST || v.level == RiskLevel.DANGER) {
            suspicious.insert(SuspiciousMessage(0, now, pkg, message.sender, message.text, v.level, v.reasons))
        }
        if (v.level == RiskLevel.DANGER) remember(pkg, pkg in apps, message.sender, analysis, source, now)
        val reason = v.reasons.firstOrNull()?.let { getString(it.textRes()) }.orEmpty()
        val company = analysis.company
        val action = v.action.text(this, company?.name, company?.phone).orEmpty()
        val call =
            company?.phone?.takeIf { v.action == UserAction.CALL_COMPANY }?.let { phone ->
                AlertAction(
                    getString(eu.lelaps.core.ui.R.string.call_company_button, company.name),
                    PendingIntent.getActivity(
                        this,
                        CALL_REQUEST,
                        dialIntent(phone),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        // QA N1: open the list inside the main app (a separate screen sometimes only brought Home forward).
        val open =
            eu.lelaps.core.ui.DeepLink.intent(this, eu.lelaps.core.ui.DeepLink.SUSPICIOUS_MESSAGES)?.let {
                PendingIntent.getActivity(
                    this,
                    OPEN_LIST_REQUEST,
                    it,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
        notifier.show(
            Alert(
                key = "message",
                level = v.level,
                title =
                    getString(
                        if (v.level ==
                            RiskLevel.DANGER
                        ) {
                            R.string.msg_alert_danger
                        } else {
                            R.string.msg_alert_caution
                        },
                        // Security check L7: the sender's name is chosen by the sender; never a long or hidden text.
                        SafeLabel.of(message.sender),
                    ),
                text = listOf(action, reason).filter { it.isNotBlank() }.joinToString(" "),
                contentIntent = open,
                action = call,
            ),
        )
    }

    /**
     * Phase 30, dangerous messages only: stop the links' sites for 7 days, warn with a banner when the app opens
     * (3 days), and remove the app's own notification so the alert people see is Lelaps' (the message stays in the
     * app). A chat notification that also shows other messages is kept (security check L7).
     */
    private suspend fun remember(
        pkg: String,
        listed: Boolean,
        sender: String,
        analysis: Analysis,
        source: Source,
        now: Long,
    ) {
        val shorteners = rules.current().global?.shortenerDomains.orEmpty()
        val sites = MessageLinks.toBlock(analysis.links, shorteners, listedApp = listed)
        settings.update { s ->
            val held = DangerMemory.hold(s, sites, now, now + MessageLinks.BLOCK_DAYS * DAY_MS)
            DangerMemory.warn(
                held,
                OpenWarning(now, pkg, SafeLabel.of(sender), now + DangerMemory.WARN_DAYS * DAY_MS),
                now,
            )
        }
        Log.w(TAG, "dangerous message: ${sites.size} site(s) stopped for ${MessageLinks.BLOCK_DAYS} days")
        if (!source.removable) {
            Log.i(TAG, "chat notification kept: it also shows other messages")
            return
        }
        try {
            cancelNotification(source.key)
        } catch (e: SecurityException) {
            Log.w(TAG, "could not remove the message notification", e)
        }
    }

    override fun onDestroy() {
        openWarnings.stop()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "Messages"
        const val MAX_SEEN = 200
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val OPEN_LIST_REQUEST = 7301
        const val CALL_REQUEST = 7302
    }
}

/**
 * Security check H3: the listener remembered messages by `(package + text).hashCode()`, a 32-bit number. Two
 * different texts with the same number counted as one message, so a prepared harmless SMS made Lelaps skip the
 * next scam. The key is now a SHA-256 of app, sender and text.
 */
internal object MessageKey {
    fun of(
        pkg: String,
        sender: String,
        text: String,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(pkg, sender, text).forEach {
            digest.update(it.toByteArray(Charsets.UTF_8))
            digest.update(0)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Which notifications are read as messages. The pack list covers known apps; any other app is read only
 * when its notification says it is an email or a chat message (Android category or chat layout), so new
 * mail and chat apps work without a list update. Ongoing notifications (calls, music) are never messages.
 */
object MessageSources {
    private val messageCategories = setOf(Notification.CATEGORY_EMAIL, Notification.CATEGORY_MESSAGE)

    fun accept(
        pkg: String,
        listed: Collection<String>,
        category: String?,
        chatLayout: Boolean,
        ongoing: Boolean,
    ): Boolean = pkg in listed || (!ongoing && (category in messageCategories || chatLayout))
}
