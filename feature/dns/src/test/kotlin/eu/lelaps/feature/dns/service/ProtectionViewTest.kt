package eu.lelaps.feature.dns.service

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtectionViewTest {
    private val now = 1_000_000L

    @Test
    fun `running and enabled is on`() {
        assertEquals(
            ProtectionView.ON,
            ProtectionView.of(DnsStatus.RUNNING, enabled = true, pausedUntil = 0, now = now),
        )
    }

    @Test
    fun `setting on but another app took the slot is not on`() {
        assertEquals(
            ProtectionView.NEEDS_ACTION,
            ProtectionView.of(DnsStatus.OTHER_VPN, enabled = true, pausedUntil = 0, now = now),
        )
    }

    @Test
    fun `setting on but nothing running is not on`() {
        for (s in listOf(DnsStatus.STOPPED, DnsStatus.NEEDS_PERMISSION, DnsStatus.OFF)) {
            assertEquals(
                s.name,
                ProtectionView.NEEDS_ACTION,
                ProtectionView.of(s, enabled = true, pausedUntil = 0, now = now),
            )
        }
    }

    @Test
    fun `pause in the future is paused`() {
        assertEquals(
            ProtectionView.PAUSED,
            ProtectionView.of(DnsStatus.PAUSED, enabled = true, pausedUntil = now + 60_000, now = now),
        )
    }

    @Test
    fun `pause that ended while status still says paused is on`() {
        assertEquals(
            ProtectionView.ON,
            ProtectionView.of(DnsStatus.PAUSED, enabled = true, pausedUntil = now - 1, now = now),
        )
    }

    @Test
    fun `private dns warning still counts as running but needs action`() {
        assertEquals(
            ProtectionView.NEEDS_ACTION,
            ProtectionView.of(DnsStatus.PRIVATE_DNS, enabled = true, pausedUntil = 0, now = now),
        )
    }

    @Test
    fun `turned off by the user is off whatever the status`() {
        assertEquals(
            ProtectionView.OFF,
            ProtectionView.of(DnsStatus.RUNNING, enabled = false, pausedUntil = 0, now = now),
        )
        assertEquals(ProtectionView.OFF, ProtectionView.of(DnsStatus.OFF, enabled = false, pausedUntil = 0, now = now))
    }

    @Test
    fun `another vpn app is active - do not ask android, never take its place`() {
        var asked = false
        val d =
            AutoStart.decide(enabled = true, otherVpnActive = true, justRevoked = false, hasConsent = {
                asked = true
                true
            })
        assertEquals(AutoStart.Decision.Show(DnsStatus.OTHER_VPN), d)
        assertEquals(false, asked)
    }

    @Test
    fun `no other vpn and permission given - start`() {
        assertEquals(
            AutoStart.Decision.Start,
            AutoStart.decide(enabled = true, otherVpnActive = false, justRevoked = false, hasConsent = {
                true
            }),
        )
    }

    @Test
    fun `no other vpn and no permission - ask the user`() {
        assertEquals(
            AutoStart.Decision.Show(DnsStatus.NEEDS_PERMISSION),
            AutoStart.decide(enabled = true, otherVpnActive = false, justRevoked = false, hasConsent = { false }),
        )
    }

    @Test
    fun `turned off - nothing, and android is not asked`() {
        var asked = false
        assertEquals(
            AutoStart.Decision.Nothing,
            AutoStart.decide(enabled = false, otherVpnActive = false, justRevoked = false, hasConsent = {
                asked = true
                true
            }),
        )
        assertEquals(false, asked)
    }

    @Test
    fun `just lost the slot - other app may not be listed yet, still never ask`() {
        var asked = false
        val d =
            AutoStart.decide(enabled = true, otherVpnActive = false, justRevoked = true, hasConsent = {
                asked = true
                true
            })
        assertEquals(AutoStart.Decision.Show(DnsStatus.OTHER_VPN), d)
        assertEquals(false, asked)
    }

    @Test
    fun `revoked recently means within 15 seconds`() {
        assertEquals(true, AutoStart.justRevoked(revokedAt = 1_000, now = 1_000 + 14_999))
        assertEquals(false, AutoStart.justRevoked(revokedAt = 1_000, now = 1_000 + 15_000))
        assertEquals(false, AutoStart.justRevoked(revokedAt = 0, now = 1_000))
    }
}
