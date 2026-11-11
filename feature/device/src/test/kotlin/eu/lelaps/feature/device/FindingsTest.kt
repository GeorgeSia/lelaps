package eu.lelaps.feature.device

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.ui.status.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindingsTest {
    private fun app(
        pkg: String,
        level: RiskLevel,
        malware: Boolean = false,
        signer: String? = "k",
    ) = AuditedApp(
        packageName = pkg,
        label = "Label $pkg",
        source = InstallSource.OTHER,
        powers = AppPowers(notificationAccess = true),
        knownMalware = malware,
        userTrusted = false,
        signer = signer,
        verdict =
            Verdict(
                level,
                if (level == RiskLevel.SAFE) emptyList() else listOf(ReasonCode.APP_NOTIFICATION_ACCESS),
                UserAction.NONE,
            ),
    )

    @Test
    fun `each risky app is one finding with its name and reasons, worst first`() {
        val f =
            AppFindings.from(
                listOf(app("a", RiskLevel.CAUTION), app("b", RiskLevel.SAFE), app("c", RiskLevel.DANGER)),
            ) {
            }
        assertEquals(listOf("app:c", "app:a"), f.map { it.id })
        assertEquals(UiText.Plain("Label c"), f[0].title)
        assertEquals(1, f[0].reasons.size)
    }

    @Test
    fun `dangerous app - main action remove, can be trusted`() {
        val f = AppFindings.from(listOf(app("c", RiskLevel.DANGER))) {}.single()
        assertEquals(R.string.app_alert_remove, f.action?.label)
        assertTrue(f.more.any { it.label == R.string.app_trust })
    }

    @Test
    fun `caution app - main action opens its settings`() {
        val f = AppFindings.from(listOf(app("a", RiskLevel.CAUTION))) {}.single()
        assertEquals(R.string.device_app_settings, f.action?.label)
    }

    @Test
    fun `known malware cannot be trusted`() {
        val f = AppFindings.from(listOf(app("m", RiskLevel.DANGER, malware = true))) {}.single()
        assertTrue(f.more.none { it.label == R.string.app_trust })
    }

    @Test
    fun `health items become findings with fix only when a page exists`() {
        val items =
            listOf(
                HealthItem(
                    "lock",
                    RiskLevel.DANGER,
                    R.string.health_component_title,
                    R.string.health_status_fix,
                    fix = null,
                ),
                HealthItem("ok", RiskLevel.SAFE, R.string.health_component_title, R.string.health_status_ok),
            )
        val f = HealthFindings.from(items).single()
        assertEquals("health:lock", f.id)
        assertNull(f.action)
    }
}
