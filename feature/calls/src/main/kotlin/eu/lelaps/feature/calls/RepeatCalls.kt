package eu.lelaps.feature.calls

import eu.lelaps.core.data.settings.RepeatCallSettings
import eu.lelaps.core.data.settings.RepeatCallers
import java.text.Normalizer
import java.util.Locale

/**
 * Phase 29 "Someone needs me": the same chosen person calls again within a few minutes while the phone is on
 * silent or vibrate, so that call rings out loud. Plain logic here; Android parts in RepeatCallWatcher.
 */
class RepeatCallRule {
    private val last = HashMap<String, Long>()

    /** People remembered now (only for the time window, only in memory). */
    val remembered: Int get() = last.size

    /** Records a call from [key] and returns true if the same person called within [windowMillis] before. */
    fun onCall(
        key: String,
        now: Long,
        windowMillis: Long,
    ): Boolean {
        last.entries.removeAll { now - it.value > windowMillis }
        val before = last[key]
        last[key] = now
        return before != null && now - before in 0..windowMillis
    }

    companion object {
        private val marks = Regex("\\p{Mn}+")
        private val spaces = Regex("\\s+")

        /** The same name as the phone shows it, without case, accents or extra spaces. */
        fun key(name: String): String =
            Normalizer
                .normalize(name.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(marks, "")
                .replace('ς', 'σ')
                .replace(spaces, " ")
    }
}

enum class CallStage { RINGING, ANSWERED, OTHER }

enum class Ringer { NORMAL, VIBRATE, SILENT }

/** What Phase 29 needs to know about a contact; null when the name is not in the contacts. */
data class ContactMatch(
    val starred: Boolean,
)

/** Reads the phone app's call notification (any phone app: it is a standard Android notification). */
object CallNotices {
    /** Values of Notification.EXTRA_CALL_TYPE (Android 12+ call layout). */
    const val TYPE_INCOMING = 1
    const val TYPE_ONGOING = 2
    const val TYPE_SCREENING = 3

    /**
     * The phone state ([phoneRinging], null when Lelaps may not read it) decides first: Samsung's phone app marks a
     * ringing call as "ongoing". Without it, the call layout type decides ([callType] 0 = no call layout: the call
     * counts as ringing until its notification goes away).
     */
    fun stage(
        category: String?,
        callType: Int,
        phoneRinging: Boolean?,
    ): CallStage =
        when {
            category != "call" -> CallStage.OTHER
            callType == TYPE_SCREENING -> CallStage.OTHER
            phoneRinging == true -> CallStage.RINGING
            phoneRinging == false -> CallStage.ANSWERED
            callType == TYPE_ONGOING -> CallStage.ANSWERED
            else -> CallStage.RINGING
        }

    /**
     * Only the phone app's own notice counts: the default phone app, or an app that came with the phone (Samsung shows
     * calls with its preinstalled "incallui"). An installed app could post a fake "call" to make the phone ring.
     */
    fun fromPhoneApp(
        pkg: String,
        defaultDialer: String?,
        systemApp: Boolean,
    ): Boolean = pkg == defaultDialer || systemApp

    /** A saved contact shows a name; a caller who is not saved shows a number. */
    fun savedName(title: String?): String? = title?.trim()?.takeIf { t -> t.any { it.isLetter() } }
}

object RepeatCallPolicy {
    /** Is this caller one of the people the user chose? [number] only when the phone app gives it. */
    fun allowed(
        s: RepeatCallSettings,
        name: String,
        number: String?,
        contact: ContactMatch?,
    ): Boolean {
        val key = RepeatCallRule.key(name)
        if (s.skip.any { RepeatCallRule.key(it) == key }) return false
        return when (s.who) {
            RepeatCallers.OFF -> false
            RepeatCallers.PICKED ->
                s.people.any { p ->
                    RepeatCallRule.key(p.name) == key || (number != null && sameNumber(p.number, number))
                }
            RepeatCallers.FAVORITES -> contact?.starred == true
            RepeatCallers.ALL -> contact != null
        }
    }

    /** Same phone number, written with or without the country code. */
    fun sameNumber(
        a: String,
        b: String,
    ): Boolean {
        val x = a.filter(Char::isDigit)
        val y = b.filter(Char::isDigit)
        return x.length >= MIN_DIGITS && y.length >= MIN_DIGITS && x.takeLast(MIN_DIGITS) == y.takeLast(MIN_DIGITS)
    }

    private const val MIN_DIGITS = 9

    /** Ring only on silent or vibrate; Do Not Disturb is the user's own choice and stays. */
    fun shouldRing(
        repeated: Boolean,
        ringer: Ringer,
        doNotDisturb: Boolean,
    ): Boolean = repeated && ringer != Ringer.NORMAL && !doNotDisturb
}
