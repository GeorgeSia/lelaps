package eu.lelaps.feature.device

import eu.lelaps.core.common.RiskLevel
import eu.lelaps.feature.device.KeyboardRule.Fix
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardRuleTest {
    private fun kb(
        pkg: String = "com.example.keys",
        preinstalled: Boolean = false,
        source: InstallSource = InstallSource.PLAY,
        usesInternet: Boolean = true,
        internetBlocked: Boolean = false,
        userTrusted: Boolean = false,
        canBlock: Boolean = true,
    ) = KeyboardInfo(pkg, "Keys", preinstalled, source, usesInternet, internetBlocked, userTrusted, canBlock)

    @Test
    fun `keyboard that came with the phone is fine`() {
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(preinstalled = true, source = InstallSource.OTHER)).level)
    }

    @Test
    fun `keyboard from the phone maker is fine`() {
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(source = InstallSource.PHONE_MAKER)).level)
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(source = InstallSource.PHONE_MAKER_SHARED_KEY)).level)
    }

    @Test
    fun `well known keyboard from Google Play is fine`() {
        for (pkg in listOf("com.google.android.inputmethod.latin", "com.touchtype.swiftkey")) {
            assertEquals(pkg, RiskLevel.SAFE, KeyboardRule.check(kb(pkg = pkg)).level)
        }
    }

    @Test
    fun `well known name from outside Google Play is not trusted`() {
        val r = KeyboardRule.check(kb(pkg = "com.touchtype.swiftkey", source = InstallSource.OTHER))
        assertEquals(RiskLevel.DANGER, r.level)
    }

    @Test
    fun `other keyboard from Google Play with internet asks to block its internet`() {
        val r = KeyboardRule.check(kb())
        assertEquals(RiskLevel.CAUTION, r.level)
        assertEquals(Fix.BLOCK_INTERNET, r.fix)
    }

    @Test
    fun `from the maker store counts like Google Play`() {
        assertEquals(RiskLevel.CAUTION, KeyboardRule.check(kb(source = InstallSource.MAKER_STORE)).level)
    }

    @Test
    fun `without website protection the fix is to change keyboard`() {
        assertEquals(Fix.CHANGE_KEYBOARD, KeyboardRule.check(kb(canBlock = false)).fix)
    }

    @Test
    fun `keyboard from outside Google Play with internet should be changed`() {
        val r = KeyboardRule.check(kb(source = InstallSource.OTHER))
        assertEquals(RiskLevel.DANGER, r.level)
        assertEquals(Fix.CHANGE_KEYBOARD, r.fix)
    }

    @Test
    fun `no internet means nothing to send`() {
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(usesInternet = false, source = InstallSource.OTHER)).level)
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(internetBlocked = true, source = InstallSource.OTHER)).level)
    }

    @Test
    fun `keyboard the user trusts is fine`() {
        assertEquals(RiskLevel.SAFE, KeyboardRule.check(kb(userTrusted = true, source = InstallSource.OTHER)).level)
    }

    @Test
    fun `safe result has no fix`() {
        assertEquals(Fix.NONE, KeyboardRule.check(kb(preinstalled = true)).fix)
    }
}
