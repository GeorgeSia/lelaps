package eu.lelaps.feature.dns.service

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.lists.ListSnapshot
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.UiText
import eu.lelaps.feature.dns.R
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Security check L2: Home says when the lists are old, so failed downloads do not go unseen. */
class WebProtectionComponentTest {
    private val holder = DnsStatusHolder().apply { set(DnsStatus.RUNNING) }
    private val settings = mockk<SettingsRepository> { every { settings } returns flowOf(AppSettings()) }
    private val snapshot = MutableStateFlow(ListSnapshot(updatedVersion = 2026122203))
    private val lists = mockk<ListStore> { every { snapshot } returns this@WebProtectionComponentTest.snapshot }
    private val now = ZonedDateTime.of(2026, 12, 22, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
    private val component = WebProtectionComponent(holder, settings, lists) { now }

    @Test
    fun `fresh lists keep protection safe`() =
        runTest {
            assertEquals(RiskLevel.SAFE, component.status.first().level)
        }

    @Test
    fun `lists older than three days need attention with the number of days`() =
        runTest {
            snapshot.value = ListSnapshot(updatedVersion = 2026121205)
            val status = component.status.first()
            assertEquals(RiskLevel.CAUTION, status.level)
            assertEquals(R.string.dns_status_lists_old, status.text)
            val finding = status.findings.single()
            assertEquals(UiText.Res(R.string.dns_lists_old, "10"), finding.title)
            assertEquals(R.string.dns_fix_update_lists, finding.action?.label)
        }
}
