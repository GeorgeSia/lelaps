package eu.lelaps.feature.device

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DeviceRulesTest {
    @Test
    fun `sideloaded app with accessibility is danger`() {
        val v = AuditRules.verdict(InstallSource.OTHER, AppPowers(accessibility = true), knownMalware = false)
        assertEquals(RiskLevel.DANGER, v.level)
        assertTrue(ReasonCode.APP_NOT_FROM_PLAY in v.reasons)
        assertEquals(UserAction.UNINSTALL_APP, v.action)
    }

    @Test
    fun `play app with accessibility is caution, with overlay only is safe`() {
        assertEquals(
            RiskLevel.CAUTION,
            AuditRules.verdict(InstallSource.PLAY, AppPowers(accessibility = true), false).level,
        )
        assertEquals(RiskLevel.SAFE, AuditRules.verdict(InstallSource.PLAY, AppPowers(overlay = true), false).level)
    }

    @Test
    fun `known malware is always danger`() {
        assertEquals(RiskLevel.DANGER, AuditRules.verdict(InstallSource.PLAY, AppPowers(), true).level)
        assertEquals(
            RiskLevel.DANGER,
            AuditRules.verdict(InstallSource.PHONE_MAKER, AppPowers(), true, userTrusted = true).level,
        )
    }

    @Test
    fun `plain sideloaded app is safe`() {
        assertEquals(RiskLevel.SAFE, AuditRules.verdict(InstallSource.OTHER, AppPowers(), false).level)
    }

    @Test
    fun `patch age levels`() {
        val today = LocalDate.of(2026, 11, 10)
        assertEquals(RiskLevel.SAFE, HealthRules.patchLevel("2026-10-01", today))
        assertEquals(RiskLevel.CAUTION, HealthRules.patchLevel("2026-02-01", today))
        assertEquals(RiskLevel.DANGER, HealthRules.patchLevel("2024-05-05", today))
        assertEquals(RiskLevel.CAUTION, HealthRules.patchLevel("bad", today))
    }

    @Test
    fun `root signs`() {
        assertTrue(HealthRules.rootSigns("test-keys") { false })
        assertTrue(HealthRules.rootSigns("release-keys") { it == "/system/xbin/su" })
        assertFalse(HealthRules.rootSigns("release-keys") { false })
    }

    @Test
    fun `bank app detection`() {
        assertTrue(BankApps.isBank("gr.nbg.app", "NBG Mobile Banking", emptyList()))
        assertTrue(BankApps.isBank("x.y", "Eurobank", emptyList()))
        assertTrue(BankApps.isBank("com.piraeus", "winbank", emptyList()))
        assertTrue(BankApps.isBank("com.custom", "Custom", listOf("com.custom")))
        assertFalse(BankApps.isBank("com.spotify.music", "Spotify", emptyList()))
    }
}
