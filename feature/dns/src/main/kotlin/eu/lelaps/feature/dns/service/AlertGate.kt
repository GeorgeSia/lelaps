package eu.lelaps.feature.dns.service

/**
 * When a website alert may show: once per key (an app and list entry, or a list entry) every [everyMs], and at
 * most [maxPerHour] in all, because a web page can make the browser look up many listed names (Phase 32 review
 * M7, security check L1). Every lookup is still blocked; only the alert waits.
 */
class AlertGate(
    private val everyMs: Long = DAY_MS,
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
        if (before != null && now - before < everyMs) return false
        while (recent.isNotEmpty() && now - recent.first() >= HOUR_MS) recent.removeFirst()
        if (recent.size >= maxPerHour) return false
        recent.addLast(now)
        last[key] = now
        if (last.size > MAX_KEYS) last.entries.removeAll { now - it.value >= everyMs }
        return true
    }

    companion object {
        const val HOUR_MS = 60 * 60 * 1000L
        const val DAY_MS = 24 * HOUR_MS
        private const val MAX_KEYS = 1000
    }
}

/**
 * Security check L1: random sub-names of one listed site made one privacy-report row each, kept for 30 days.
 * Rows are counted per list entry, and at most [maxPerDay] new rows a day are kept.
 */
class StatRows(
    private val maxPerDay: Int = 2000,
) {
    private var day = -1
    private val seen = HashSet<Any>()

    @Synchronized
    fun admit(
        today: Int,
        key: Any,
    ): Boolean {
        if (today != day) {
            day = today
            seen.clear()
        }
        if (key in seen) return true
        if (seen.size >= maxPerDay) return false
        seen += key
        return true
    }
}
