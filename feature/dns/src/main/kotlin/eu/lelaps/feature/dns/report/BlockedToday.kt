package eu.lelaps.feature.dns.report

import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.DomainStat

/** One line in "Blocked today". */
data class BlockedAddress(
    val domain: String,
    val count: Int,
    /** A known spyware server (Phase 32): listed first and marked. */
    val spyware: Boolean = false,
)

/** "Blocked today" in the website filter: each address once, most attempts first (QA B8). */
object BlockedToday {
    fun merge(
        rows: List<DomainStat>,
        limit: Int,
    ): List<BlockedAddress> =
        rows
            .filter { it.category != DomainCategory.APP_BLOCKED }
            .groupBy { it.domain }
            .map { (domain, list) ->
                BlockedAddress(domain, list.sumOf { it.count }, list.any { it.category == DomainCategory.SPYWARE })
            }.sortedWith(compareByDescending<BlockedAddress> { it.spyware }.thenByDescending { it.count })
            .take(limit)
}
