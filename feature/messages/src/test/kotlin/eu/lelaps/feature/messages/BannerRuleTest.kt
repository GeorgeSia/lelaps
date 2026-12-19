package eu.lelaps.feature.messages

import eu.lelaps.core.data.settings.OpenWarning
import org.junit.Assert.assertEquals
import org.junit.Test

class BannerRuleTest {
    private val sms = OpenWarning(id = 1, pkg = "sms", sender = "Bank", until = 1_000)

    @Test
    fun `shows when the app that got the message comes to the front`() {
        val rule = BannerRule()
        assertEquals(BannerRule.Step.None, rule.step("launcher", listOf(sms), now = 0))
        assertEquals(BannerRule.Step.Show(listOf(sms)), rule.step("sms", listOf(sms), now = 1))
        assertEquals(BannerRule.Step.None, rule.step("sms", listOf(sms), now = 2))
    }

    @Test
    fun `hides when another app comes to the front and shows again next time`() {
        val rule = BannerRule()
        rule.step("sms", listOf(sms), now = 0)
        assertEquals(BannerRule.Step.Hide, rule.step("launcher", listOf(sms), now = 1))
        assertEquals(BannerRule.Step.Show(listOf(sms)), rule.step("sms", listOf(sms), now = 2))
    }

    @Test
    fun `a new dangerous message while the app is open shows at once`() {
        val rule = BannerRule()
        assertEquals(BannerRule.Step.None, rule.step("sms", emptyList(), now = 0))
        assertEquals(BannerRule.Step.Show(listOf(sms)), rule.step("sms", listOf(sms), now = 1))
    }

    @Test
    fun `ended warnings and other apps' warnings do not show`() {
        val rule = BannerRule()
        assertEquals(BannerRule.Step.None, rule.step("sms", listOf(sms), now = 1_000))
        assertEquals(BannerRule.Step.None, rule.step("viber", listOf(sms), now = 5))
    }

    @Test
    fun `after OK nothing shows until a new warning`() {
        val rule = BannerRule()
        rule.step("sms", listOf(sms), now = 0)
        rule.closed()
        assertEquals(BannerRule.Step.None, rule.step("sms", emptyList(), now = 1))
        val next = sms.copy(id = 2)
        assertEquals(BannerRule.Step.Show(listOf(next)), rule.step("sms", listOf(next), now = 2))
    }
}
