package eu.lelaps.feature.dns.report

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.apps.AppAccess
import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.DomainStat
import eu.lelaps.core.rules.CollectedData
import eu.lelaps.core.rules.TrackerCatalog
import eu.lelaps.core.rules.TrackerCompany
import eu.lelaps.core.rules.TrackerKind

/** Blocked attempts to one tracker company. [company] is null for trackers not in our list. */
data class CompanyHits(
    val company: TrackerCompany?,
    val count: Int,
    /** Blocked web addresses, most attempts first (at most [PrivacyReportRules.TOP_DOMAINS]). */
    val domains: List<String> = emptyList(),
)

/**
 * One app in the privacy report (F3, v1.2 details).
 * We cannot see what an app tried to send (blocked requests send nothing; other traffic is encrypted).
 * So we show who the tracker is, what that company says it collects, and what the app can reach.
 */
data class AppReport(
    val packageName: String,
    val label: String,
    val trackerHits: Int,
    val blockedThreats: Int,
    val companies: List<CompanyHits>,
    val collects: List<CollectedData>,
    val access: List<AppAccess>,
    val level: RiskLevel,
    /** Show "talks to advertising companies…" (QA C5: not for analytics-only apps). */
    val adsWithPersonalData: Boolean = false,
)

/** Pure rules for the report card. */
object PrivacyReportRules {
    const val TOP_DOMAINS = 3
    private val adKinds = setOf(TrackerKind.ADS, TrackerKind.ATTRIBUTION)

    fun build(
        packageName: String,
        label: String,
        rows: List<DomainStat>,
        catalog: TrackerCatalog,
        access: Set<AppAccess>,
    ): AppReport {
        val trackers = rows.filter { it.category == DomainCategory.TRACKER }
        val companies =
            trackers
                .groupBy { catalog.companyFor(it.domain) }
                .map { (c, list) ->
                    val byDomain =
                        list
                            .groupBy { it.domain }
                            .mapValues { (_, l) -> l.sumOf { it.count } }
                            .entries
                            .sortedByDescending { it.value }
                    CompanyHits(c, list.sumOf { it.count }, byDomain.take(TOP_DOMAINS).map { it.key })
                }
                .sortedWith(compareBy<CompanyHits> { it.company == null }.thenByDescending { it.count })
        val known = companies.mapNotNull { it.company }
        val collects = known.flatMap { it.collects }.toSet().sortedBy { it.ordinal }
        val threats = rows.filter { it.category == DomainCategory.SCAM }.sumOf { it.count }
        return AppReport(
            packageName = packageName,
            label = label,
            trackerHits = trackers.sumOf { it.count },
            blockedThreats = threats,
            companies = companies,
            collects = collects,
            access = access.sortedBy { it.ordinal },
            level = level(known, access, threats),
            adsWithPersonalData = known.any { it.kind in adKinds } && access.any { it.personal },
        )
    }

    /** CAUTION only for ad trackers in an app that can reach personal data, or for blocked dangerous sites. */
    fun level(
        companies: List<TrackerCompany>,
        access: Set<AppAccess>,
        threats: Int,
    ): RiskLevel {
        val adTrackers = companies.any { it.kind in adKinds }
        val personal = access.any { it.personal }
        return if (threats > 0 || (adTrackers && personal)) RiskLevel.CAUTION else RiskLevel.SAFE
    }
}
