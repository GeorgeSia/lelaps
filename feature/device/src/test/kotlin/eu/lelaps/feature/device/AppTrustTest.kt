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

    private val prefixes = MakerTrust.DEFAULT_MAKER_PREFIXES

    private fun kind(
        keys: Set<String>,
        pkg: String = "com.samsung.accessory.neobeanmgr",
        testKeys: Boolean = false,
        systemUid: Boolean = false,
    ) = MakerTrust.makerKind(keys, systemSigners, setOf(platformKey), testKeys, pkg, prefixes, systemUid)

    @Test
    fun `app signed like a preinstalled maker app is a phone maker app`() {
        assertEquals(MakerKind.OWN_KEY, kind(setOf(samsungKey), pkg = "com.example.any"))
    }

    @Test
    fun `shared system key counts only with a maker package name (fold 3 - buds, watch, email)`() {
        assertEquals(MakerKind.SHARED_KEY, kind(setOf(platformKey), pkg = "com.samsung.accessory.neobeanmgr"))
        assertEquals(MakerKind.SHARED_KEY, kind(setOf(platformKey), pkg = "com.samsung.wearable.watch7plugin"))
        assertEquals(MakerKind.SHARED_KEY, kind(setOf(platformKey), pkg = "com.sec.android.app.voicenote"))
    }

    @Test
    fun `shared system key with any other name is not trusted (leaked keys signed malware in 2022)`() {
        assertEquals(MakerKind.NONE, kind(setOf(platformKey), pkg = "com.android.power"))
        assertEquals(MakerKind.NONE, kind(setOf(platformKey), pkg = "com.samsungx.fake"))
    }

    @Test
    fun `shared system key app running with full system rights is not trusted`() {
        assertEquals(MakerKind.NONE, kind(setOf(platformKey), systemUid = true))
    }

    @Test
    fun `test-keys builds trust no maker key (public AOSP keys)`() {
        assertEquals(MakerKind.NONE, kind(setOf(samsungKey), testKeys = true))
        assertEquals(MakerKind.NONE, kind(setOf(platformKey), testKeys = true))
    }

    @Test
    fun `unknown key or no key is not a maker app`() {
        assertEquals(MakerKind.NONE, kind(setOf("ff99")))
        assertEquals(MakerKind.NONE, kind(emptySet()))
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
    fun `install source order - maker app, then play, then maker store, else other`() {
        assertEquals(InstallSource.PHONE_MAKER, MakerTrust.source(true, MakerKind.OWN_KEY, true))
        assertEquals(InstallSource.PHONE_MAKER_SHARED_KEY, MakerTrust.source(true, MakerKind.SHARED_KEY, true))
        assertEquals(
            InstallSource.PLAY,
            MakerTrust.source(isPlay = true, makerKind = MakerKind.NONE, isMakerStore = true),
        )
        assertEquals(InstallSource.MAKER_STORE, MakerTrust.source(false, MakerKind.NONE, true))
        assertEquals(InstallSource.OTHER, MakerTrust.source(false, MakerKind.NONE, false))
    }

    @Test
    fun `shared key maker app is safe with notification access or device admin`() {
        val v =
            AuditRules.verdict(
                InstallSource.PHONE_MAKER_SHARED_KEY,
                AppPowers(notificationAccess = true, deviceAdmin = true, overlay = true),
                false,
            )
        assertEquals(RiskLevel.SAFE, v.level)
    }

    @Test
    fun `shared key maker app with accessibility is caution, not danger`() {
        val v = AuditRules.verdict(InstallSource.PHONE_MAKER_SHARED_KEY, AppPowers(accessibility = true), false)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(listOf(ReasonCode.APP_ACCESSIBILITY), v.reasons)
        assertEquals(UserAction.REVIEW_APP, v.action)
    }

    @Test
    fun `shared key maker app put on the phone by hand is a caution with any power`() {
        // Security check L3: malware signed with a leaked system key and named like a maker app.
        val v =
            AuditRules.verdict(
                InstallSource.PHONE_MAKER_SHARED_KEY,
                AppPowers(notificationAccess = true, deviceAdmin = true, overlay = true),
                false,
                sideloaded = true,
            )
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(
            listOf(
                ReasonCode.APP_DEVICE_ADMIN,
                ReasonCode.APP_NOTIFICATION_ACCESS,
                ReasonCode.APP_OVERLAY,
                ReasonCode.APP_NOT_FROM_PLAY,
            ),
            v.reasons,
        )
        assertEquals(UserAction.REVIEW_APP, v.action)
        assertEquals(
            RiskLevel.SAFE,
            AuditRules.verdict(InstallSource.PHONE_MAKER_SHARED_KEY, AppPowers(), false, sideloaded = true).level,
        )
    }

    @Test
    fun `only clear cases count as put on the phone by hand`() {
        val preinstalled = setOf("com.android.vending", "com.sec.android.preloadinstaller", "com.android.chrome")

        fun byHand(
            installing: String?,
            initiating: String?,
        ) = MakerTrust.sideloaded(installing, initiating) { it in preinstalled }
        // A store, the phone's own setup, or no installer at all (Samsung Email on the Fold 3).
        assertFalse(byHand("com.android.vending", "com.android.vending"))
        assertFalse(byHand("com.sec.android.preloadinstaller", null))
        assertFalse(byHand(null, null))
        // An APK file from a browser, a cable, or another app that installs apps.
        assertTrue(byHand("com.google.android.packageinstaller", "com.android.chrome"))
        assertTrue(byHand(null, "com.android.shell"))
        assertTrue(byHand("com.apk.downloader", "com.apk.downloader"))
    }

    @Test
    fun `shared key maker app that is known malware is danger`() {
        assertEquals(
            RiskLevel.DANGER,
            AuditRules.verdict(InstallSource.PHONE_MAKER_SHARED_KEY, AppPowers(), knownMalware = true).level,
        )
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

    @Test
    fun `an app that becomes more dangerous is alerted again`() {
        val yellow = AlertBook.key("com.x", RiskLevel.CAUTION)
        val red = AlertBook.key("com.x", RiskLevel.DANGER)
        val c = AlertBook.update(alertedBefore = setOf(yellow), dangerNow = setOf(red))
        assertEquals(setOf(red), c.fresh)
        assertEquals(setOf(yellow), c.cleared)
        assertEquals("com.x", AlertBook.packageOf(red))
    }

    @Test
    fun `apps alerted by older versions are not alerted again`() {
        // Before Phase 32 only red apps were alerted, stored by name alone.
        val c = AlertBook.update(AlertBook.migrate(setOf("bad1")), setOf(AlertBook.key("bad1", RiskLevel.DANGER)))
        assertTrue(c.fresh.isEmpty())
        assertTrue(c.cleared.isEmpty())
    }

    @Test
    fun `old signing keys of an app count for the lists`() {
        assertEquals(setOf("new", "old"), AppAudit.listKeys(current = setOf("new"), history = listOf("old", "new")))
        assertEquals(setOf("a", "b"), AppAudit.listKeys(current = setOf("a", "b"), history = emptyList()))
    }
}

class RealInstallerTest {
    @Test
    fun `a cable install that claims Google Play counts as its real starter`() {
        // adb "pm install -i com.android.vending": Android records the shell as the real starter.
        assertEquals("com.android.shell", MakerTrust.realInstaller("com.android.vending", "com.android.shell"))
    }

    @Test
    fun `a real Play install stays Play`() {
        assertEquals("com.android.vending", MakerTrust.realInstaller("com.android.vending", "com.android.vending"))
    }

    @Test
    fun `no recorded starter keeps the installer`() {
        // Android 10, preinstalled apps and apps installed before Android 11 have no starter.
        assertEquals("com.android.vending", MakerTrust.realInstaller("com.android.vending", null))
        assertEquals(null, MakerTrust.realInstaller(null, null))
    }

    @Test
    fun `a store started install counts as that store`() {
        assertEquals("com.android.vending", MakerTrust.realInstaller("com.example.helper", "com.android.vending"))
    }
}
