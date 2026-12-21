package eu.lelaps.feature.dns.service

/**
 * When a spyware alert may show (Phase 32): once a day per app and list entry, and at most [maxPerHour]
 * in all, because a web page can make the browser look up many listed servers (review M7). Every lookup
 * is still blocked and kept in the history; only the alert waits.
 */
class SpywareAlertGate(
    private val maxPerHour: Int = 3,
) {
    private val last = HashMap<String, Long>()
    private val recent = ArrayDeque<Long>()

    @Synchronized
    fun allow(
        key: String,
        now: Long,
    ): Boolean {
        val before = last[key]
        if (before != null && now - before < DAY_MS) return false
        while (recent.isNotEmpty() && now - recent.first() >= HOUR_MS) recent.removeFirst()
        if (recent.size >= maxPerHour) return false
        recent.addLast(now)
        last[key] = now
        if (last.size > MAX_KEYS) last.entries.removeAll { now - it.value >= DAY_MS }
        return true
    }

    private companion object {
        const val HOUR_MS = 60 * 60 * 1000L
        const val DAY_MS = 24 * HOUR_MS
        const val MAX_KEYS = 1000
    }
}
