package eu.lelaps.core.lists

import java.time.DateTimeException
import java.time.LocalDate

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
}
