package eu.lelaps.feature.calls

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertAction
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.alerts.NotificationWatcher
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.settings.RepeatCallers
import eu.lelaps.core.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 29 "Someone needs me". Calls from saved contacts never reach the call screening service, so this reads
 * the phone app's standard call notification (Lelaps' notification access) and works with any phone app. Who
 * called and when is kept only in memory, for the chosen minutes.
 */
@Singleton
class RepeatCallWatcher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val clock: Clock,
        private val ring: LoudRing,
        private val contacts: ContactBook,
        private val notifier: AlertNotifier,
        dispatchers: DispatcherProvider,
    ) : NotificationWatcher {
        private val rule = RepeatCallRule()

        /** One at a time, in order: a call can end while Lelaps is still deciding. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val scope = CoroutineScope(SupervisorJob() + dispatchers.default.limitedParallelism(1))

        /** Notification key of the call that rings now (phone apps reuse the key for the next call). */
        @Volatile private var ringing: String? = null
        private var loud = false
        private var watch: Job? = null

        override fun onPosted(sbn: StatusBarNotification) {
            val n = sbn.notification ?: return
            if (n.category != Notification.CATEGORY_CALL) {
                // Some phone apps turn the call notification into a "missed call" one instead of removing it.
                if (sbn.key == ringing) scope.launch { if (sbn.key == ringing) end() }
                return
            }
            if (!phoneApp(sbn.packageName)) return
            val type = n.extras.getInt(EXTRA_CALL_TYPE, 0)
            val stage = CallNotices.stage(n.category, type, phoneRinging())
            val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val person = personUri(n)
            scope.launch {
                when (stage) {
                    CallStage.RINGING ->
                        if (sbn.key != ringing) {
                            ringing = sbn.key
                            incoming(sbn.key, title, person)
                        }
                    CallStage.ANSWERED -> if (sbn.key == ringing) quiet()
                    CallStage.OTHER -> Unit
                }
            }
        }

        override fun onRemoved(sbn: StatusBarNotification) {
            if (sbn.notification?.category != Notification.CATEGORY_CALL) return
            scope.launch { if (sbn.key == ringing) end() }
        }

        /** After Lelaps was stopped during such a call, put the alarm volume back as it was. */
        override fun onConnected() {
            scope.launch { if (ringing == null && ring.pending()) ring.stop() }
        }

        private suspend fun incoming(
            key: String,
            title: String?,
            person: String?,
        ) {
            val s = settings.current().repeatCalls
            if (s.who == RepeatCallers.OFF) return
            val name = CallNotices.savedName(title) ?: return
            val number = person?.takeIf { it.startsWith("tel:") }?.let { Uri.decode(it.removePrefix("tel:")) }
            val needsBook = s.who == RepeatCallers.FAVORITES || s.who == RepeatCallers.ALL
            val contact = if (needsBook) contacts.find(name, person) else null
            if (!RepeatCallPolicy.allowed(s, name, number, contact)) return
            val repeated = rule.onCall(RepeatCallRule.key(name), clock.nowMillis(), s.window() * MINUTE)
            if (!RepeatCallPolicy.shouldRing(repeated, ring.ringer(), ring.doNotDisturb())) return
            if (ring.inCall() || !ring.start()) return
            loud = true
            Log.i(TAG, "repeated call from a chosen person: ringing")
            notice(name)
            watch =
                scope.launch {
                    // Stop as soon as the call is answered; when the call's notification goes away, end() stops it.
                    var waited = 0L
                    while (ringing == key && waited < MAX_RING_MS && !ring.inCall() && phoneRinging() != false) {
                        delay(POLL_MS)
                        waited += POLL_MS
                    }
                    if (ringing == key) quiet()
                }
        }

        /** Stops the sound; the call stays known until its notification goes away. */
        private fun quiet() {
            watch = null
            if (loud) {
                loud = false
                ring.stop()
                Log.i(TAG, "repeated call answered or over: ringing stopped")
            }
        }

        private fun end() {
            ringing = null
            watch?.cancel()
            quiet()
        }

        private fun notice(name: String) {
            notifier.show(
                Alert(
                    key = NOTICE_KEY,
                    level = RiskLevel.SAFE,
                    title = context.getString(R.string.repeat_notice_title, name),
                    text = context.getString(R.string.repeat_notice_text),
                    action =
                        AlertAction(
                            context.getString(R.string.repeat_notice_skip, name),
                            RepeatCallReceiver.skip(context, name),
                        ),
                ),
            )
        }

        private fun phoneApp(pkg: String): Boolean {
            val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            if (pkg == dialer) return true
            val system =
                try {
                    val flags = context.packageManager.getApplicationInfo(pkg, 0).flags
                    flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                } catch (e: PackageManager.NameNotFoundException) {
                    Log.w(TAG, "call notice from an app that cannot be checked", e)
                    false
                }
            return CallNotices.fromPhoneApp(pkg, dialer, system)
        }

        /** Null when Lelaps may not read the phone state. */
        private fun phoneRinging(): Boolean? {
            if (!granted(context, Manifest.permission.READ_PHONE_STATE)) return null
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return null
            return try {
                @Suppress("DEPRECATION")
                tm.callState == TelephonyManager.CALL_STATE_RINGING
            } catch (e: SecurityException) {
                Log.w(TAG, "phone state not readable", e)
                null
            }
        }

        private fun personUri(n: Notification): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
            val p =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    n.extras.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    n.extras.getParcelable(Notification.EXTRA_CALL_PERSON)
                }
            return p?.uri
        }

        companion object {
            const val NOTICE_KEY = "repeat_call"
            private const val TAG = "RepeatCalls"

            /** Notification.EXTRA_CALL_TYPE (Android 12); the same text on older phones never matches. */
            private const val EXTRA_CALL_TYPE = "android.callType"
            private const val MINUTE = 60_000L
            private const val POLL_MS = 1_000L
            private const val MAX_RING_MS = 90_000L
        }
    }

private fun granted(
    context: Context,
    permission: String,
) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Rings one call through the alarm sound, which silent and vibrate never mute on any Android phone. Silent mode and
 * Do Not Disturb are never changed (an app that sets "silent" also turns on Do Not Disturb on many phones).
 */
@Singleton
class LoudRing
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val audio = context.getSystemService(AudioManager::class.java)
        private val nm = context.getSystemService(NotificationManager::class.java)
        private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private var tone: Ringtone? = null

        fun ringer(): Ringer =
            when (audio?.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> Ringer.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> Ringer.VIBRATE
                else -> Ringer.NORMAL
            }

        fun doNotDisturb(): Boolean {
            val f = nm?.currentInterruptionFilter ?: return false
            return f != NotificationManager.INTERRUPTION_FILTER_ALL &&
                f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }

        /** A call is answered (Android sets this mode for every phone app). */
        fun inCall(): Boolean =
            audio?.mode == AudioManager.MODE_IN_CALL || audio?.mode == AudioManager.MODE_IN_COMMUNICATION

        fun start(): Boolean {
            if (tone != null) return true
            val a = audio ?: return false
            if (a.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                // Alarm sound turned all the way down: raise it for this call only, put it back after.
                try {
                    prefs.edit().putInt(KEY_VOLUME, 0).commit()
                    val max = a.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    a.setStreamVolume(AudioManager.STREAM_ALARM, (max * 2 + 2) / 3, 0)
                } catch (e: SecurityException) {
                    Log.w(TAG, "could not raise the alarm sound", e)
                }
            }
            val uri =
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    ?: Settings.System.DEFAULT_RINGTONE_URI
            tone =
                RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes =
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    isLooping = true
                    play()
                }
            if (tone == null) {
                Log.w(TAG, "no ringtone to play")
                stop()
                return false
            }
            return true
        }

        fun pending(): Boolean = prefs.contains(KEY_VOLUME)

        fun stop() {
            tone?.stop()
            tone = null
            val volume = prefs.getInt(KEY_VOLUME, NONE)
            prefs.edit().clear().apply()
            if (volume == NONE) return
            try {
                audio?.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
            } catch (e: SecurityException) {
                Log.w(TAG, "could not put the alarm sound back", e)
            }
        }

        private companion object {
            const val TAG = "RepeatCalls"
            const val PREFS = "repeat_calls"
            const val KEY_VOLUME = "alarm_volume"
            const val NONE = -1
        }
    }

/** Finds a caller in the contacts; only for "Favorites" and "All my contacts" (contacts permission). */
@Singleton
class ContactBook
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun allowed(): Boolean = granted(context, Manifest.permission.READ_CONTACTS)

        /** [personUri]: the contact link or "tel:" number the phone app gives, if any. */
        fun find(
            name: String,
            personUri: String?,
        ): ContactMatch? {
            if (!allowed()) return null
            return try {
                val byLink =
                    when {
                        personUri == null -> null
                        Uri.parse(
                            personUri,
                        ).authority == ContactsContract.AUTHORITY -> starred(Uri.parse(personUri), null)
                        personUri.startsWith("tel:") ->
                            starred(
                                Uri.withAppendedPath(
                                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                                    Uri.encode(Uri.decode(personUri.removePrefix("tel:"))),
                                ),
                                null,
                            )
                        else -> null
                    }
                byLink ?: starred(ContactsContract.Contacts.CONTENT_URI, name)
            } catch (e: SecurityException) {
                Log.w(TAG, "contacts not readable", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "contact link not readable", e)
                null
            }
        }

        private fun starred(
            uri: Uri,
            name: String?,
        ): ContactMatch? {
            val where = name?.let { "${ContactsContract.Contacts.DISPLAY_NAME} = ?" }
            context.contentResolver
                .query(uri, arrayOf(ContactsContract.Contacts.STARRED), where, name?.let { arrayOf(it) }, null)
                ?.use { c ->
                    if (!c.moveToFirst()) return null
                    var star = false
                    do {
                        star = star || c.getInt(0) == 1
                    } while (c.moveToNext())
                    return ContactMatch(starred = star)
                }
            return null
        }

        private companion object {
            const val TAG = "RepeatCalls"
        }
    }

/** Notification button "Not for {name}". */
@AndroidEntryPoint
class RepeatCallReceiver : BroadcastReceiver() {
    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var notifier: AlertNotifier

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val name = intent.getStringExtra(EXTRA_NAME) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                settings.update { s ->
                    s.copy(repeatCalls = s.repeatCalls.copy(skip = (s.repeatCalls.skip + name).distinct()))
                }
                notifier.cancel(RepeatCallWatcher.NOTICE_KEY)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_NAME = "name"
        private const val ACTION = "eu.lelaps.calls.REPEAT_SKIP"

        fun skip(
            context: Context,
            name: String,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                name.hashCode(),
                Intent(context, RepeatCallReceiver::class.java).setAction(ACTION).putExtra(EXTRA_NAME, name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
