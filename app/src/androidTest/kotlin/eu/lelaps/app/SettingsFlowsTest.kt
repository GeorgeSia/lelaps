package eu.lelaps.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.ui.DeepLink
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Settings, website filter and notification links (QA S9, B8, B9, N1, onboarding steps). */
@RunWith(AndroidJUnit4::class)
class SettingsFlowsTest : LelapsUiTest() {
    @Test
    fun settingsListTheBatteryStepWithTheOtherSetupSteps() {
        openSettings()
        scrollTo(str("step_battery_title")).assertIsDisplayed()
    }

    @Test
    fun languageSwitchesToGreekAndBack() {
        openSettings()
        try {
            compose.onNodeWithText(str("lang_el")).performClick()
            waitFor("Ρυθμίσεις")
        } finally {
            compose.onNodeWithText(str("lang_en")).performClick()
            waitFor("Settings")
        }
    }

    /** Phase 29: "Someone needs me" choice on the Calls screen. */
    @Test
    fun callsScreenLetsTheUserChooseWhoseRepeatedCallsRing() {
        openSettings()
        scrollTo(str("calls_title")).performClick()
        waitFor(str("repeat_title"))
        try {
            scrollTo(str("repeat_picked")).performClick()
            waitFor(str("repeat_add"))
            scrollTo(str("repeat_minutes", 5))
            compose.onNode(hasText("+") and hasClickAction()).performClick()
            waitFor(str("repeat_minutes", 6))
            compose.onNode(hasText("−") and hasClickAction()).performClick()
            waitFor(str("repeat_minutes", 5))
        } finally {
            scrollTo(str("repeat_off")).performClick()
            compose.waitUntil(TIMEOUT) { !exists(str("repeat_add")) }
        }
    }

    @Test
    fun ownDomainCanBeBlockedThenAllowedThenRemoved() {
        openSettings()
        scrollTo(str("adv_title")).performClick()
        waitFor(str("adv_web_protection"))
        scrollTo(str("adv_own_title"))

        addOwn(blocked = true)
        compose.waitUntil(TIMEOUT) { inList("⛔ $DOMAIN") }
        // Same address again as allowed: moves to the allow list, never shown twice (B9 crash).
        addOwn(blocked = false)
        compose.waitUntil(TIMEOUT) { inList("✓ $DOMAIN") }
        assertFalse(inList("⛔ $DOMAIN"))

        val row = scrollTo("✓ $DOMAIN")
        nearest(hasContentDescription(str("adv_remove")) and hasClickAction(), row).performClick()
        compose.waitUntil(TIMEOUT) { !inList("✓ $DOMAIN") }
    }

    @Test
    fun notificationLinkOpensTheSuspiciousMessagesList() {
        val activity = compose.activity
        activity.startActivity(DeepLink.intent(activity, DeepLink.SUSPICIOUS_MESSAGES))
        waitFor(str("susp_title"))
    }

    private fun addOwn(blocked: Boolean) {
        scrollTo(str(if (blocked) "adv_own_block" else "adv_own_allow"))
        compose
            .onNode(hasText(str(if (blocked) "adv_own_block" else "adv_own_allow")) and hasClickAction() and isRadioRow)
            .performClick()
        val field = compose.onNode(hasSetTextAction() and hasText(str("adv_own_hint")))
        field.performTextInput(DOMAIN)
        nearest(hasText(str("adv_add")) and hasClickAction(), field).performClick()
        compose.waitForIdle()
    }

    /** The node matching [matcher] on the same line as [anchor] (rows repeat the same buttons). */
    private fun nearest(
        matcher: SemanticsMatcher,
        anchor: SemanticsNodeInteraction,
    ): SemanticsNodeInteraction {
        val y = anchor.fetchSemanticsNode().boundsInRoot.center.y
        val nodes = compose.onAllNodes(matcher).fetchSemanticsNodes()
        val index = nodes.indices.minBy { abs(nodes[it].boundsInRoot.center.y - y) }
        return compose.onAllNodes(matcher)[index]
    }

    private companion object {
        const val DOMAIN = "ui-test.example.com"

        /** Radio rows are selectable; the "Allow" buttons under "Blocked today" are not. */
        val isRadioRow = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
    }
}
