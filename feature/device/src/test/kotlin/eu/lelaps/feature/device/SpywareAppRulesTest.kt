package eu.lelaps.feature.device

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import org.junit.Assert.assertEquals
import org.junit.Test

class SpywareAppRulesTest {
    private fun match(
        source: InstallSource,
        name: Boolean = false,
        cert: Boolean = false,
        stalker: Boolean = false,
        stalkerCert: Boolean = false,
    ) = SpywareRules.match(
        source,
        nameOnSpyList = name,
        certOnSpyList = cert,
        nameOnStalkerList = stalker,
        certOnStalkerList = stalkerCert,
    )

    @Test
    fun `a spyware certificate is spyware outside a store`() {
        assertEquals(SpyMatch.SPYWARE, match(InstallSource.OTHER, cert = true, stalker = true))
    }

    @Test
    fun `a spyware certificate from a store can be checked by the owner`() {
        // One wrong certificate in the public list must not flag a popular Play app for good (review M1).
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.PLAY, cert = true))
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.MAKER_STORE, cert = true, name = true))
    }

    @Test
    fun `a spyware name is spyware outside Play, only a name match on Play`() {
        assertEquals(SpyMatch.SPYWARE, match(InstallSource.OTHER, name = true))
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.PLAY, name = true))
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.MAKER_STORE, name = true))
    }

    @Test
    fun `apps signed like the phone maker are checked by name only, and only made yellow`() {
        // Security check L3: leaked maker keys signed malware, so these apps are checked too. Their key may be the
        // shared system key, which also signs Galaxy Buds: a certificate entry must never flag them.
        assertEquals(SpyMatch.NONE, match(InstallSource.PHONE_MAKER, cert = true))
        assertEquals(SpyMatch.NONE, match(InstallSource.PHONE_MAKER_SHARED_KEY, cert = true, stalkerCert = true))
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.PHONE_MAKER_SHARED_KEY, name = true))
        assertEquals(SpyMatch.SPYWARE_NAME, match(InstallSource.PHONE_MAKER, name = true, cert = true))
        assertEquals(SpyMatch.STALKERWARE, match(InstallSource.PHONE_MAKER_SHARED_KEY, stalker = true))
    }

    @Test
    fun `a stalkerware certificate counts outside apps signed like the phone maker`() {
        assertEquals(SpyMatch.STALKERWARE, match(InstallSource.OTHER, stalkerCert = true))
    }

    @Test
    fun `stalkerware is its own match`() {
        assertEquals(SpyMatch.STALKERWARE, match(InstallSource.PLAY, stalker = true))
        assertEquals(SpyMatch.NONE, match(InstallSource.OTHER))
    }

    @Test
    fun `known spyware is red and trust does not hide it`() {
        val v = AuditRules.verdict(InstallSource.OTHER, AppPowers(), false, userTrusted = true, spy = SpyMatch.SPYWARE)
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(listOf(ReasonCode.APP_KNOWN_SPYWARE), v.reasons)
        assertEquals(UserAction.UNINSTALL_APP, v.action)
    }

    @Test
    fun `a name match on Play is yellow and trust hides it`() {
        val v = AuditRules.verdict(InstallSource.PLAY, AppPowers(), false, spy = SpyMatch.SPYWARE_NAME)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(listOf(ReasonCode.APP_SPYWARE_NAME), v.reasons)
        assertEquals(UserAction.GET_HELP, v.action)
        val trusted = AuditRules.verdict(InstallSource.PLAY, AppPowers(), false, true, SpyMatch.SPYWARE_NAME)
        assertEquals(RiskLevel.SAFE, trusted.level)
    }

    @Test
    fun `stalkerware is yellow with what to do, never red from the list alone`() {
        val v = AuditRules.verdict(InstallSource.PLAY, AppPowers(), false, spy = SpyMatch.STALKERWARE)
        assertEquals(RiskLevel.CAUTION, v.level)
        assertEquals(listOf(ReasonCode.APP_STALKERWARE), v.reasons)
        assertEquals(UserAction.GET_HELP, v.action)
    }

    @Test
    fun `stalkerware with control powers from outside Play stays red, help first`() {
        val v =
            AuditRules.verdict(InstallSource.OTHER, AppPowers(accessibility = true), false, spy = SpyMatch.STALKERWARE)
        assertEquals(RiskLevel.DANGER, v.level)
        assertEquals(ReasonCode.APP_STALKERWARE, v.reasons.first())
        assertEquals(UserAction.GET_HELP, v.action)
    }

    @Test
    fun `stalkerware the owner trusts is safe (a family app)`() {
        val v =
            AuditRules.verdict(
                InstallSource.PLAY,
                AppPowers(),
                false,
                userTrusted = true,
                spy = SpyMatch.STALKERWARE,
            )
        assertEquals(RiskLevel.SAFE, v.level)
    }
}
