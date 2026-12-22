package eu.lelaps.core.lists

import java.time.DateTimeException
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** List files carry their build time as `yyyyMMddHH` (tools/list-builder). */
object ListVersion {
    fun date(version: Long): LocalDate? {
        if (version !in 1_000_000_000L..9_999_999_999L) return null
        val day = version / 100
        return try {
            LocalDate.of((day / 10_000).toInt(), (day / 100 % 100).toInt(), (day % 100).toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    /**
     * Security check L2: the phone ran for days on old lists while downloads failed, with nothing on screen.
     * The number of days when the lists are older than [STALE_AFTER_DAYS], else null.
     */
    fun staleDays(
        version: Long,
        today: LocalDate,
    ): Long? {
        val built = date(version) ?: return null
        return ChronoUnit.DAYS.between(built, today).takeIf { it > STALE_AFTER_DAYS }
    }

    const val STALE_AFTER_DAYS = 3L
}
