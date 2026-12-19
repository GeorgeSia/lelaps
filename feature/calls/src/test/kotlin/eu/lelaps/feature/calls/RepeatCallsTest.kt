package eu.lelaps.feature.calls

import eu.lelaps.core.data.settings.PickedPerson
import eu.lelaps.core.data.settings.RepeatCallSettings
import eu.lelaps.core.data.settings.RepeatCallers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatCallsTest {
    private val min = 60_000L

    @Test
    fun `only the phone app's own call notice counts`() {
        assertTrue(CallNotices.fromPhoneApp("com.example.dialer", "com.example.dialer", systemApp = false))
        assertTrue(CallNotices.fromPhoneApp("com.samsung.android.incallui", "com.samsung.android.dialer", true))
        assertFalse(CallNotices.fromPhoneApp("com.installed.app", "com.samsung.android.dialer", systemApp = false))
        assertFalse(CallNotices.fromPhoneApp("com.installed.app", null, systemApp = false))
    }

    @Test
    fun `second call within the window repeats`() {
        val rule = RepeatCallRule()
        assertFalse(rule.onCall("mama", 0, 5 * min))
        assertTrue(rule.onCall("mama", 4 * min, 5 * min))
    }

    @Test
    fun `second call after the window does not repeat`() {
        val rule = RepeatCallRule()
        rule.onCall("mama", 0, 5 * min)
        assertFalse(rule.onCall("mama", 6 * min, 5 * min))
    }

    @Test
    fun `third call counts from the second`() {
        val rule = RepeatCallRule()
        rule.onCall("mama", 0, 5 * min)
        rule.onCall("mama", 4 * min, 5 * min)
        assertTrue(rule.onCall("mama", 8 * min, 5 * min))
    }

    @Test
    fun `calls from two people do not add up`() {
        val rule = RepeatCallRule()
        rule.onCall("mama", 0, 5 * min)
        assertFalse(rule.onCall("eleni", min, 5 * min))
    }

    @Test
    fun `old calls are forgotten`() {
        val rule = RepeatCallRule()
        rule.onCall("mama", 0, 5 * min)
        rule.onCall("eleni", 60 * min, 5 * min)
        assertEquals(1, rule.remembered)
    }

    @Test
    fun `call layout decides the stage`() {
        assertEquals(CallStage.RINGING, CallNotices.stage("call", CallNotices.TYPE_INCOMING, null))
        assertEquals(CallStage.ANSWERED, CallNotices.stage("call", CallNotices.TYPE_ONGOING, null))
        assertEquals(CallStage.OTHER, CallNotices.stage("msg", CallNotices.TYPE_INCOMING, true))
        assertEquals(CallStage.OTHER, CallNotices.stage("call", CallNotices.TYPE_SCREENING, true))
    }

    /** Samsung's phone app marks a ringing call as "ongoing" (Fold 3 test 2026-12-19). */
    @Test
    fun `phone state wins over the call layout`() {
        assertEquals(CallStage.RINGING, CallNotices.stage("call", CallNotices.TYPE_ONGOING, true))
        assertEquals(CallStage.ANSWERED, CallNotices.stage("call", CallNotices.TYPE_INCOMING, false))
    }

    @Test
    fun `without call layout the phone state decides`() {
        assertEquals(CallStage.RINGING, CallNotices.stage("call", 0, true))
        assertEquals(CallStage.ANSWERED, CallNotices.stage("call", 0, false))
        assertEquals(CallStage.RINGING, CallNotices.stage("call", 0, null))
    }

    @Test
    fun `a number is not a saved name`() {
        assertNull(CallNotices.savedName("+30 691 234 5678"))
        assertNull(CallNotices.savedName("  "))
        assertNull(CallNotices.savedName(null))
        assertEquals("Μαμά", CallNotices.savedName(" Μαμά "))
    }

    @Test
    fun `names match without case or accents`() {
        assertEquals(RepeatCallRule.key("Μαμά"), RepeatCallRule.key(" ΜΑΜΑ "))
        assertEquals(RepeatCallRule.key("Eleni  Papa"), RepeatCallRule.key("eleni papa"))
    }

    @Test
    fun `picked people are allowed by name or number`() {
        val s =
            RepeatCallSettings(
                who = RepeatCallers.PICKED,
                people = listOf(PickedPerson("Μαμά", "+306911111111")),
            )
        assertTrue(RepeatCallPolicy.allowed(s, "ΜΑΜΑ", null, null))
        assertTrue(RepeatCallPolicy.allowed(s, "Mom", "+306911111111", null))
        assertFalse(RepeatCallPolicy.allowed(s, "Eleni", "+306922222222", null))
    }

    @Test
    fun `numbers match with or without the country code`() {
        assertTrue(RepeatCallPolicy.sameNumber("+30 691 111 1111", "6911111111"))
        assertFalse(RepeatCallPolicy.sameNumber("+306911111111", "+306911111112"))
        assertFalse(RepeatCallPolicy.sameNumber("112", "112"))
    }

    @Test
    fun `favorites and all contacts need the contact book`() {
        val fav = RepeatCallSettings(who = RepeatCallers.FAVORITES)
        assertTrue(RepeatCallPolicy.allowed(fav, "Eleni", null, ContactMatch(starred = true)))
        assertFalse(RepeatCallPolicy.allowed(fav, "Eleni", null, ContactMatch(starred = false)))
        assertFalse(RepeatCallPolicy.allowed(fav, "Eleni", null, null))
        val all = RepeatCallSettings(who = RepeatCallers.ALL)
        assertTrue(RepeatCallPolicy.allowed(all, "Eleni", null, ContactMatch(starred = false)))
        assertFalse(RepeatCallPolicy.allowed(all, "Eleni", null, null))
    }

    @Test
    fun `off and skipped people are never allowed`() {
        assertFalse(RepeatCallPolicy.allowed(RepeatCallSettings(), "Eleni", null, ContactMatch(true)))
        val s = RepeatCallSettings(who = RepeatCallers.ALL, skip = listOf("eleni"))
        assertFalse(RepeatCallPolicy.allowed(s, "Eleni", null, ContactMatch(true)))
    }

    @Test
    fun `rings only when quiet and not do not disturb`() {
        assertTrue(RepeatCallPolicy.shouldRing(repeated = true, ringer = Ringer.SILENT, doNotDisturb = false))
        assertTrue(RepeatCallPolicy.shouldRing(repeated = true, ringer = Ringer.VIBRATE, doNotDisturb = false))
        assertFalse(RepeatCallPolicy.shouldRing(repeated = true, ringer = Ringer.NORMAL, doNotDisturb = false))
        assertFalse(RepeatCallPolicy.shouldRing(repeated = true, ringer = Ringer.SILENT, doNotDisturb = true))
        assertFalse(RepeatCallPolicy.shouldRing(repeated = false, ringer = Ringer.SILENT, doNotDisturb = false))
    }

    @Test
    fun `minutes stay in range`() {
        assertEquals(2, RepeatCallSettings(minutes = 0).window())
        assertEquals(15, RepeatCallSettings(minutes = 99).window())
        assertEquals(5, RepeatCallSettings().window())
    }
}
