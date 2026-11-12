package eu.lelaps.core.community

/** One stored report. [reporter] is the server's keyed code of the app ID, never the raw ID. */
data class StoredReport(
    val reporter: String,
    val reason: Reason,
    val company: String?,
    val at: Long,
)

/** A number on the shared list. */
data class Listing(
    val reason: Reason,
    val company: String?,
    val phones: Int,
    val expiresAt: Long,
)

/**
 * When a reported number joins the shared list (Phase 19a, user decisions 2026-11-12):
 * - only reports from the last year count, each phone once (its latest report);
 * - Scam needs 3 different phones, any mix of reasons needs 5;
 * - reason = most chosen (tie: [Reason] order, scam first);
 * - company name only if the operator approved it, and only for the company reason;
 * - the entry expires 1 year after the last report.
 */
object ListingRules {
    const val YEAR_MS = 365L * 24 * 60 * 60 * 1000
    const val SCAM_PHONES = 3
    const val ANY_PHONES = 5

    fun listing(
        reports: List<StoredReport>,
        now: Long,
        approvedNames: Set<String> = emptySet(),
        isProtected: Boolean = false,
    ): Listing? {
        if (isProtected) return null
        val latest =
            reports
                .filter { it.at > now - YEAR_MS }
                .groupBy { it.reporter }
                .values
                .map { perPhone -> perPhone.maxBy { it.at } }
        val votes = latest.groupingBy { it.reason }.eachCount()
        val scam = votes[Reason.SCAM] ?: 0
        if (scam < SCAM_PHONES && latest.size < ANY_PHONES) return null
        val reason = Reason.entries.maxWith(compareBy<Reason> { votes[it] ?: 0 }.thenByDescending { it.ordinal })
        val approved = approvedNames.map { it.lowercase() }.toSet()
        val company =
            if (reason != Reason.COMPANY) {
                null
            } else {
                latest
                    .mapNotNull { it.company }
                    .filter { it.lowercase() in approved }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
            }
        return Listing(reason, company, latest.size, latest.maxOf { it.at } + YEAR_MS)
    }
}
