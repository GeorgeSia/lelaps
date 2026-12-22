package eu.lelaps.feature.dns.service

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.data.db.DomainStat
import eu.lelaps.core.data.db.DomainStatDao
import eu.lelaps.core.lists.BlockCategory
import eu.lelaps.feature.dns.engine.Decision
import eu.lelaps.feature.dns.engine.FilterEvent
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Security check L1: random sub-names of a listed site flooded the privacy report and the alerts. */
@RunWith(AndroidJUnit4::class)
class DnsEventRecorderTest {
    private val rows = mutableListOf<DomainStat>()
    private val stats =
        mockk<DomainStatDao>(relaxed = true) {
            coEvery { increment(any(), any(), any(), any()) } returns 0
            coEvery { upsert(any()) } answers { rows += firstArg<DomainStat>() }
        }
    private val shown = mutableListOf<Alert>()
    private val notifier =
        object : AlertNotifier {
            override fun show(alert: Alert): Boolean = shown.add(alert)

            override fun cancel(key: String) = Unit
        }
    private var now = 1_766_400_000_000L
    private val recorder =
        DnsEventRecorder(ApplicationProvider.getApplicationContext(), stats, mockk(relaxed = true), notifier) { now }

    private fun blocked(
        name: String,
        entry: String,
        category: BlockCategory,
    ) = FilterEvent(uid = null, domain = name, decision = Decision.BLOCKED, category = category, entry = entry)

    @Test
    fun `random sub-names of one listed site make one report row`() =
        runTest {
            repeat(400) { recorder.onEvent(blocked("r$it.appsflyer.com", "appsflyer.com", BlockCategory.TRACKER)) }
            recorder.flush()
            assertEquals(listOf("appsflyer.com"), rows.map { it.domain })
            assertEquals(400, rows.single().count)
        }

    @Test
    fun `random sub-names of one scam site make one alert`() {
        repeat(50) { recorder.onEvent(blocked("r$it.scam.example", "scam.example", BlockCategory.THREAT)) }
        assertEquals(1, shown.size)
        // Many different listed sites from one page: a few alerts an hour, not one each.
        repeat(50) { recorder.onEvent(blocked("x.scam$it.example", "scam$it.example", BlockCategory.THREAT)) }
        assertEquals(5, shown.size)
        now += 2 * 60 * 60 * 1000L
        recorder.onEvent(blocked("again.scam.example", "scam.example", BlockCategory.THREAT))
        assertEquals(6, shown.size)
    }
}
