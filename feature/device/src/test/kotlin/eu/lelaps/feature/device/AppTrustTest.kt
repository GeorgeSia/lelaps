package eu.lelaps.feature.device

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.settings.TrustedApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1 review: phone-maker apps (e.g. Galaxy Buds / Galaxy Watch plugins) were false 🔴 alarms. */
class AppTrustTest {
    private val samsungKey = "aa11"
    private val platformKey = "pp00"
    private val googleKey = "gg22"
    private val systemSigners = setOf(samsungKey, platformKey, googleKey)

    @Test
    fun `app signed like a preinstalled maker app is a phone maker app`() {
        assertTrue(
            MakerTrust.isMakerApp(setOf(samsungKey), systemSigners, excluded = setOf(platformKey), testKeys = false),
        )
    }

    @Test
    fun `platform key never counts (leaked platform keys signed malware in 2022)`() {
        assertFalse(
            MakerTrust.isMakerApp(setOf(platformKey), systemSigners, excluded = setOf(platformKey), testKeys = false),
        )
    }

    @Test
    fun `test-keys builds trust no maker key (public AOSP keys)`() {
        assertFalse(MakerTrust.isMakerApp(setOf(samsungKey), systemSigners, excluded = emptySet(), testKeys = true))
    }

    @Test
    fun `unknown key or no key is not a maker app`() {
        assertFalse(MakerTrust.isMakerApp(setOf("ff99"), systemSigners, emptySet(), false))
        assertFalse(MakerTrust.isMakerApp(emptySet(), systemSigners, emptySet(), false))
    }

    @Test
    fun `maker store counts only when the store itself came with the phone`() {
        val stores = setOf("com.sec.android.app.samsungapps")
        assertTrue(MakerTrust.isMakerStore("com.sec.android.app.samsungapps", stores) { true })
        assertFalse(MakerTrust.isMakerStore("com.sec.android.app.samsungapps", stores) { false })
        assertFalse(MakerTrust.isMakerStore("com.example.store", stores) { true })
        assertFalse(MakerTrust.isMakerStore(null, stores) { true })
    }

    @Test
    fun `install source order - play, then maker app, then maker store, else other`() {
        assertEquals(InstallSource.PLAY, MakerTrust.source(isPlay = true, isMakerApp = true, isMakerStore = true))
        assertEquals(InstallSource.PHONE_MAKER, MakerTrust.source(false, true, true))
        assertEquals(InstallSource.MAKER_STORE, MakerTrust.source(false, false, true))
        assertEquals(InstallSource.OTHER, MakerTrust.source(false, false, false))
    }

    @Test
    fun `galaxy buds plugin with notification access from phone maker is safe`() {
        val v =
            AuditRules.verdict(
                InstallSource.PHONE_MAKER,
                AppPowers(notificationAccess = true, overlay = true),
                false,
            )
        assertEquals(RiskLevel.SAFE, v.level)
        assertTrue(v.reasons.isEmpty())
    }

    @Test
    fun `maker store app is treated like a play app`() {
        assertEquals(
            RiskLevel.SAFE,
            AuditRules.verdict(InstallSource.MAKER_STORE, AppPowers(notificationAccess = true), false).level,
        )
        assertEquals(
            RiskLevel.CAUTION,
            AuditRules.verdict(InstallSource.MAKER_STORE, AppPowers(deviceAdmin = true), false).level,
        )
    }

    @Test
    fun `unknown app with notification access only is caution, not danger`() {
        val v = AuditRules.verdict(InstallSource.OTHER, AppPowers(notificationAccess = true), false)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(UserAction.REVIEW_APP, v.action)
        assertTrue(ReasonCode.APP_NOTIFICATION_ACCESS in v.reasons)
        assertTrue(ReasonCode.APP_NOT_FROM_PLAY in v.reasons)
    }

    @Test
    fun `unknown app with device admin is danger`() {
        assertEquals(
            RiskLevel.DANGER,
            AuditRules.verdict(InstallSource.OTHER, AppPowers(deviceAdmin = true), false).level,
        )
    }

    @Test
    fun `user trusted app is safe unless known malware`() {
        assertEquals(
            RiskLevel.SAFE,
            AuditRules.verdict(InstallSource.OTHER, AppPowers(accessibility = true), false, userTrusted = true).level,
        )
        assertEquals(
            RiskLevel.DANGER,
            AuditRules.verdict(InstallSource.OTHER, AppPowers(), knownMalware = true, userTrusted = true).level,
        )
    }

    @Test
    fun `trust entry matches package and signing key`() {
        val trusted = listOf(TrustedApp("com.x", "k1"))
        assertTrue(MakerTrust.isUserTrusted("com.x", setOf("k1", "k2"), trusted))
        assertFalse(MakerTrust.isUserTrusted("com.x", setOf("k9"), trusted))
        assertFalse(MakerTrust.isUserTrusted("com.y", setOf("k1"), trusted))
    }
}

class AlertBookTest {
    @Test
    fun `alerts new dangerous apps once and clears apps that became safe`() {
        val c = AlertBook.update(alertedBefore = setOf("buds", "bad1"), dangerNow = setOf("bad1", "bad2"))
        assertEquals(setOf("bad2"), c.fresh)
        assertEquals(setOf("buds"), c.cleared)
        assertEquals(setOf("bad1", "bad2"), c.alerted)
    }
}
