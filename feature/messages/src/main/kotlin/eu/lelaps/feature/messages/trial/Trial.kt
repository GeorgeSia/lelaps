package eu.lelaps.feature.messages.trial

import android.content.Context
import android.content.pm.ApplicationInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One alert the trial would have shown. No text, no sender, no app (development-steps 22.9). */
@Serializable
data class TrialAlert(
    val day: Int,
    val time: String,
    val channel: String,
    val level: RiskLevel,
    val reasons: List<ReasonCode> = emptyList(),
)

/** Trial results: messages checked per "day|channel", and the alerts that would have been shown. */
@Serializable
data class TrialData(
    val checked: Map<String, Int> = emptyMap(),
    val alerts: List<TrialAlert> = emptyList(),
)

/** Pure trial rules (unit tested). */
object TrialRules {
    const val MAX_ALERTS = 500
    private val sms = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms")
    private val email =
        setOf("com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail")

    /** Kind of app only: "sms", "email" or "chat". */
    fun channelOf(pkg: String): String =
        when {
            pkg in sms -> "sms"
            pkg in email || pkg.contains("mail") -> "email"
            else -> "chat"
        }

    fun add(
        data: TrialData,
        day: Int,
        time: String,
        channel: String,
        level: RiskLevel,
        reasons: List<ReasonCode>,
    ): TrialData {
        val key = "$day|$channel"
        val checked = data.checked + (key to (data.checked[key] ?: 0) + 1)
        val alerts =
            if (level ==
                RiskLevel.SAFE
            ) {
                data.alerts
            } else {
                (data.alerts + TrialAlert(day, time, channel, level, reasons)).takeLast(MAX_ALERTS)
            }
        return TrialData(checked, alerts)
    }

    fun checkedPerChannel(data: TrialData): Map<String, Int> =
        data.checked.entries.groupBy({ it.key.substringAfter('|') }, { it.value }).mapValues { it.value.sum() }

    fun isDebugBuild(context: Context): Boolean = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}

/** Trial results on the phone only (filesDir/trial.json). Never sent anywhere. */
@Singleton
class TrialLog
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val dispatchers: DispatcherProvider,
    ) {
        private val file = File(context.filesDir, "trial.json")
        private val mutex = Mutex()
        private val json = Json { ignoreUnknownKeys = true }
        private val state = MutableStateFlow<TrialData?>(null)
        val data: StateFlow<TrialData?> = state.asStateFlow()

        suspend fun load(): TrialData =
            withContext(dispatchers.io) {
                mutex.withLock { read().also { state.value = it } }
            }

        suspend fun record(
            day: Int,
            time: String,
            channel: String,
            level: RiskLevel,
            reasons: List<ReasonCode>,
        ) = withContext(dispatchers.io) {
            mutex.withLock {
                val next = TrialRules.add(read(), day, time, channel, level, reasons)
                write(next)
                state.value = next
            }
        }

        suspend fun clear() =
            withContext(dispatchers.io) {
                mutex.withLock {
                    file.delete()
                    state.value = TrialData()
                }
            }

        private fun read(): TrialData =
            try {
                if (file.isFile) json.decodeFromString(TrialData.serializer(), file.readText()) else TrialData()
            } catch (e: SerializationException) {
                Log.w(TAG, "trial file not readable, starting again", e)
                TrialData()
            } catch (e: IOException) {
                Log.w(TAG, "trial file not readable, starting again", e)
                TrialData()
            }

        private fun write(data: TrialData) {
            try {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(json.encodeToString(TrialData.serializer(), data))
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            } catch (e: IOException) {
                Log.w(TAG, "trial file not written", e)
            }
        }

        private companion object {
            const val TAG = "TrialLog"
        }
    }
