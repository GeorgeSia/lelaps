package eu.lelaps.core.alerts

import android.service.notification.StatusBarNotification

/**
 * Lets a feature see other apps' notifications through Lelaps' one notification listener (feature/messages), so
 * the user grants notification access once. Calls come on the listener's thread: return quickly.
 */
interface NotificationWatcher {
    fun onPosted(sbn: StatusBarNotification)

    fun onRemoved(sbn: StatusBarNotification)

    /** The listener started (after a restart too). */
    fun onConnected() = Unit
}
