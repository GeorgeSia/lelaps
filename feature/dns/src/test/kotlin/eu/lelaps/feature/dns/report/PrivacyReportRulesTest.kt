package eu.lelaps.feature.dns.report

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.apps.AppAccess
import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.DomainStat
import eu.lelaps.core.rules.CollectedData
import eu.lelaps.core.rules.TrackerCatalog
import eu.lelaps.core.rules.TrackerCompany
import eu.lelaps.core.rules.TrackerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrivacyReportRulesTest {
    private fun company(
        id: String,
        kind: TrackerKind,
        domain: String,
        collects: List<CollectedData>,
    ) = TrackerCompany(id, id.uppercase(), kind, listOf(domain), emptyList(), collects, "https://$domain/privacy")

    private val meta =
        company("meta", TrackerKind.ADS, "facebook.net", listOf(CollectedData.AD_ID, CollectedData.APP_USAGE))
    private val sentry =
        company("sentry", TrackerKind.CRASH, "sentry.io", listOf(CollectedData.DEVICE_INFO, CollectedData.CRASH_LOGS))
    private val catalog = TrackerCatalog(listOf(meta, sentry))

    private fun row(
        domain: String,
        count: Int,
        day: Int = 20261111,
        category: DomainCategory = DomainCategory.TRACKER,
    ) = DomainStat(day, "com.weather", domain, category, count)

    private fun build(
        rows: List<DomainStat>,
        access: Set<AppAccess> = emptySet(),
        androidPart: Boolean = false,
    ) = PrivacyReportRules.build("com.weather", "Weather", rows, catalog, access, androidPart)

    @Test
    fun `Android part like Shell shows no access, so no ads reason and no caution for trackers`() {
        val r = build(listOf(row("connect.facebook.net", 5)), setOf(AppAccess.PRECISE_LOCATION), androidPart = true)
        assertEquals(true, r.androidPart)
        assertEquals(emptyList<AppAccess>(), r.access)
        assertEquals(false, r.adsWithPersonalData)
        assertEquals(RiskLevel.SAFE, r.level)
    }

    @Test
    fun `Android part with a blocked dangerous site is still caution`() {
        val r =
            build(
                listOf(row("secure.eicar.org", 1, category = DomainCategory.SCAM)),
                setOf(AppAccess.SMS),
                androidPart = true,
            )
        assertEquals(RiskLevel.CAUTION, r.level)
        assertEquals(listOf("secure.eicar.org"), r.threatDomains)
    }

    @Test
    fun `blocked dangerous sites list their addresses, most attempts first, at most three`() {
        val r =
            build(
                listOf(
                    row("a.example", 1, category = DomainCategory.SCAM),
                    row("b.example", 4, category = DomainCategory.SCAM),
                    row("c.example", 2, category = DomainCategory.SCAM),
                    row("d.example", 3, category = DomainCategory.SCAM),
                    row("o1.sentry.io", 9),
                ),
            )
        assertEquals(listOf("b.example", "d.example", "c.example"), r.threatDomains)
    }

    @Test
    fun `groups blocked addresses by company, most attempts first`() {
        val r =
            build(
                listOf(
                    row("o1.sentry.io", 3),
                    row("connect.facebook.net", 10),
                    row("connect.facebook.net", 11, day = 20261110),
                    row("x.unknown-tracker.com", 2),
                ),
            )
        assertEquals(26, r.trackerHits)
        assertEquals(listOf("meta", "sentry", null), r.companies.map { it.company?.id })
        assertEquals(listOf(21, 3, 2), r.companies.map { it.count })
    }

    @Test
    fun `collected data is the union of the companies, in a fixed order`() {
        val r = build(listOf(row("o1.sentry.io", 1), row("connect.facebook.net", 1)))
        assertEquals(
            listOf(CollectedData.AD_ID, CollectedData.DEVICE_INFO, CollectedData.APP_USAGE, CollectedData.CRASH_LOGS),
            r.collects,
        )
    }

    @Test
    fun `ad tracker plus personal access is caution`() {
        val r = build(listOf(row("connect.facebook.net", 5)), setOf(AppAccess.PRECISE_LOCATION))
        assertEquals(RiskLevel.CAUTION, r.level)
    }

    @Test
    fun `ad tracker without personal access is safe (blocked)`() {
        assertEquals(
            RiskLevel.SAFE,
            build(listOf(row("connect.facebook.net", 5)), setOf(AppAccess.APPROX_LOCATION)).level,
        )
    }

    @Test
    fun `crash reporter with personal access is safe`() {
        assertEquals(RiskLevel.SAFE, build(listOf(row("o1.sentry.io", 5)), setOf(AppAccess.CONTACTS)).level)
    }

    @Test
    fun `blocked dangerous websites make it caution`() {
        val r = build(listOf(row("evil.example", 1, category = DomainCategory.SCAM)))
        assertEquals(1, r.blockedThreats)
        assertEquals(0, r.trackerHits)
        assertEquals(RiskLevel.CAUTION, r.level)
    }

    @Test
    fun `access is listed in a fixed order`() {
        val r =
            build(
                listOf(row("o1.sentry.io", 1)),
                setOf(AppAccess.MICROPHONE, AppAccess.PRECISE_LOCATION, AppAccess.CONTACTS),
            )
        assertEquals(listOf(AppAccess.PRECISE_LOCATION, AppAccess.CONTACTS, AppAccess.MICROPHONE), r.access)
    }

    @Test
    fun `each company lists its blocked addresses, most attempts first, at most three`() {
        val r =
            build(
                listOf(
                    row("a.facebook.net", 1),
                    row("b.facebook.net", 5),
                    row("c.facebook.net", 3),
                    row("d.facebook.net", 2),
                    row("b.facebook.net", 1, day = 20261110),
                ),
            )
        assertEquals(listOf("b.facebook.net", "c.facebook.net", "d.facebook.net"), r.companies.single().domains)
    }

    @Test
    fun `other trackers have no company`() {
        assertNull(build(listOf(row("a.b.c", 1))).companies.single().company)
    }

    @Test
    fun `ads reason only when an ad company is there and the app can see personal data`() {
        assertEquals(
            true,
            build(listOf(row("graph.facebook.net", 3)), setOf(AppAccess.PRECISE_LOCATION)).adsWithPersonalData,
        )
        assertEquals(false, build(listOf(row("graph.facebook.net", 3))).adsWithPersonalData)
    }

    @Test
    fun `crash or analytics trackers with blocked dangerous sites - caution, but no ads reason`() {
        val r =
            build(
                listOf(row("o1.sentry.io", 4), row("bad.example", 1, category = DomainCategory.SCAM)),
                setOf(AppAccess.PRECISE_LOCATION),
            )
        assertEquals(RiskLevel.CAUTION, r.level)
        assertEquals(false, r.adsWithPersonalData)
    }

    @Test
    fun `a known spyware server makes the app red and is listed first (Phase 32)`() {
        val report =
            build(
                listOf(
                    row("evil.test", 5, category = DomainCategory.SCAM),
                    row("c2.spy.test", 1, category = DomainCategory.SPYWARE),
                ),
            )
        assertEquals(RiskLevel.DANGER, report.level)
        assertEquals(6, report.blockedThreats)
        assertEquals(listOf("c2.spy.test", "evil.test"), report.threatDomains)
    }
}
