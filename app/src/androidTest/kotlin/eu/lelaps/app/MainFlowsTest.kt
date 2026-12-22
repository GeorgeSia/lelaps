package eu.lelaps.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke tests of the main screens (QA S2, S3, S4, S7, M2) that run on every CI build. */
@RunWith(AndroidJUnit4::class)
class MainFlowsTest : LelapsUiTest() {
    @Test
    fun homeShowsTheScoreAndTheProtections() {
        waitFor(str("score_title"))
        scrollTo(str("home_protection_title")).assertIsDisplayed()
        scrollTo(str("dns_component_title")).assertIsDisplayed()
        listOf("tab_home", "tab_check", "tab_privacy", "tab_donate").forEach { name ->
            assertTrue(name, exists(str(name)))
        }
    }

    @Test
    fun feedbackButtonLeftOfSettingsOpensTheFeedbackForm() {
        // User request 2026-12-14: feedback on Home, next to the gear, so users report wrong country data.
        val feedback = compose.onNodeWithContentDescription(str("feedback_title"))
        val settings = compose.onNodeWithContentDescription(str("settings_title"))
        val f = feedback.fetchSemanticsNode().boundsInRoot
        val g = settings.fetchSemanticsNode().boundsInRoot
        assertTrue("feedback left of the gear", f.right <= g.left)
        assertTrue("same row", kotlin.math.abs(f.center.y - g.center.y) < 1f)
        feedback.performClick()
        waitFor(str("feedback_body"))
    }

    @Test
    fun checkTabWarnsAboutALookalikeLink() {
        check("https://paypa1.com/signin")
        waitFor(str("check_result_danger"))
    }

    @Test
    fun checkTabFindsARealBankSiteSafe() {
        check("https://www.eurobank.gr")
        waitFor(str("check_result_safe"))
    }

    @Test
    fun shortLinkTickCountsForOneCheckOnly() {
        // Security check M5: short links are opened only for the check the user ticked the box for.
        tab("tab_check")
        val tick = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        tick.performClick()
        compose.onNode(hasSetTextAction()).performTextInput("https://www.eurobank.gr")
        tick.assertIsOn()
        compose
            .onNode(
                hasText(str("check_button")) and hasClickAction() and
                    !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
            ).performClick()
        waitFor(str("check_result_safe"))
        tick.assertIsOff()
    }

    @Test
    fun donateTabLinksToGitHubSponsors() {
        tab("tab_donate")
        waitFor(str("donate_github_button"))
        compose.onNode(hasText(str("donate_github_button")) and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun phoneCheckListsTheBatteryCheck() {
        tab("tab_privacy")
        compose.onNodeWithText(str("device_title")).performClick()
        waitFor(str("health_patch_title"))
        scrollTo(str("health_battery_title")).assertIsDisplayed()
    }

    private fun check(text: String) {
        tab("tab_check")
        val field = compose.onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput(text)
        compose
            .onNode(
                hasText(str("check_button")) and hasClickAction() and
                    !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
            ).performClick()
    }
}
