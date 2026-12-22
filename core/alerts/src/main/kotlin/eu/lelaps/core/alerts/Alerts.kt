package eu.lelaps.core.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel

/** Notification channels. IDs never change after release. */
enum class AlertChannel(
    val id: String,
    val importance: Int,
) {
    DANGER("danger", NotificationManager.IMPORTANCE_HIGH),
    CAUTION("caution", NotificationManager.IMPORTANCE_DEFAULT),
    INFO("info", NotificationManager.IMPORTANCE_LOW),
    SERVICE("service", NotificationManager.IMPORTANCE_MIN),
    ;

    companion object {
        fun forLevel(level: RiskLevel) =
            when (level) {
                RiskLevel.DANGER -> DANGER
                RiskLevel.CAUTION -> CAUTION
                RiskLevel.SAFE -> INFO
            }
    }
}

data class AlertAction(
    val label: String,
    val intent: PendingIntent,
    /** Lowers protection: on a locked phone, Android asks for the PIN first (Android 12+, security check M6). */
    val needsUnlock: Boolean = false,
)

/** One alert = one level + one clear action (plan §3). */
data class Alert(
    /** Same key replaces the earlier notification (e.g. "call", "wifi"). */
    val key: String,
    val level: RiskLevel,
    val title: String,
    val text: String,
    val contentIntent: PendingIntent? = null,
    val action: AlertAction? = null,
    val secondaryAction: AlertAction? = null,
    val channel: AlertChannel = AlertChannel.forLevel(level),
)

interface AlertNotifier {
    /** Returns false if notifications are off or not permitted. */
    fun show(alert: Alert): Boolean

    fun cancel(key: String)
}

class AndroidAlertNotifier(
    private val context: Context,
) : AlertNotifier {
    init {
        createChannels(context)
    }

    override fun show(alert: Alert): Boolean {
        if (!canNotify(context)) {
            Log.w(TAG, "notifications not allowed; alert ${alert.key} dropped")
            return false
        }
        val notification =
            NotificationCompat
                .Builder(context, alert.channel.id)
                .setSmallIcon(iconFor(alert.level))
                .setContentTitle(alert.title)
                .setContentText(alert.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(alert.text))
                .setPriority(priorityFor(alert.level))
                .setCategory(
                    if (alert.level ==
                        RiskLevel.DANGER
                    ) {
                        NotificationCompat.CATEGORY_ALARM
                    } else {
                        NotificationCompat.CATEGORY_STATUS
                    },
                ).setColor(ContextCompat.getColor(context, colorFor(alert.level)))
                .setAutoCancel(true)
                .setContentIntent(alert.contentIntent)
                // Security check L7: alerts can name a sender or an app. When the phone hides private content
                // on the lock screen, Android shows this short version instead.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(alert))
                .apply {
                    listOfNotNull(alert.action, alert.secondaryAction).forEach {
                        addAction(
                            NotificationCompat.Action
                                .Builder(0, it.label, it.intent)
                                .setAuthenticationRequired(it.needsUnlock)
                                .build(),
                        )
                    }
                }.build()
        @Suppress("MissingPermission") // checked in canNotify
        NotificationManagerCompat.from(context).notify(alert.key, alert.key.hashCode(), notification)
        if (alert.level == RiskLevel.DANGER) AlertHistory.dangerShown(context)
        return true
    }

    private fun publicVersion(alert: Alert) =
        NotificationCompat
            .Builder(context, alert.channel.id)
            .setSmallIcon(iconFor(alert.level))
            .setContentTitle(
                context.getString(
                    when (alert.level) {
                        RiskLevel.DANGER -> R.string.alert_public_danger
                        RiskLevel.CAUTION -> R.string.alert_public_caution
                        RiskLevel.SAFE -> R.string.alert_public_info
                    },
                ),
            ).setContentText(context.getString(R.string.alert_public_text))
            .setColor(ContextCompat.getColor(context, colorFor(alert.level)))
            .build()

    override fun cancel(key: String) {
        NotificationManagerCompat.from(context).cancel(key, key.hashCode())
    }

    companion object {
        private const val TAG = "Alerts"

        fun canNotify(context: Context): Boolean {
            val granted =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        /** The user switched off only the "danger" channel: danger alerts would be silent. */
        fun dangerChannelBlocked(context: Context): Boolean =
            NotificationManagerCompat.from(context).getNotificationChannel(AlertChannel.DANGER.id)?.importance ==
                NotificationManagerCompat.IMPORTANCE_NONE

        fun createChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val names =
                mapOf(
                    AlertChannel.DANGER to R.string.channel_danger,
                    AlertChannel.CAUTION to R.string.channel_caution,
                    AlertChannel.INFO to R.string.channel_info,
                    AlertChannel.SERVICE to R.string.channel_service,
                )
            names.forEach { (channel, name) ->
                manager.createNotificationChannel(
                    NotificationChannel(channel.id, context.getString(name), channel.importance).apply {
                        if (channel == AlertChannel.SERVICE) setShowBadge(false)
                        if (channel == AlertChannel.DANGER) enableVibration(true)
                    },
                )
            }
        }

        fun iconFor(level: RiskLevel) =
            when (level) {
                RiskLevel.SAFE -> R.drawable.ic_alert_safe
                RiskLevel.CAUTION -> R.drawable.ic_alert_caution
                RiskLevel.DANGER -> R.drawable.ic_alert_danger
            }

        private fun colorFor(level: RiskLevel) =
            when (level) {
                RiskLevel.SAFE -> R.color.alert_safe
                RiskLevel.CAUTION -> R.color.alert_caution
                RiskLevel.DANGER -> R.color.alert_danger
            }

        private fun priorityFor(level: RiskLevel) =
            when (level) {
                RiskLevel.DANGER -> NotificationCompat.PRIORITY_HIGH
                RiskLevel.CAUTION -> NotificationCompat.PRIORITY_DEFAULT
                RiskLevel.SAFE -> NotificationCompat.PRIORITY_LOW
            }
    }
}

/** When the last DANGER alert was shown (no content), so the app never asks for a rating right after one. */
object AlertHistory {
    private const val PREFS = "lelaps_alert_history"
    private const val KEY_DANGER = "last_danger_at"

    fun dangerShown(context: Context) {
        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE,
        ).edit().putLong(KEY_DANGER, System.currentTimeMillis()).apply()
    }

    fun lastDangerAt(context: Context): Long =
        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE,
        ).getLong(KEY_DANGER, 0L)
}
