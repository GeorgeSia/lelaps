package eu.lelaps.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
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
    fun donateRefusesADecimalAmountInsteadOfMakingItBigger() {
        tab("tab_donate")
        val field = compose.onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput("2.5")
        waitFor(str("donate_amount_error"))
        assertTrue(!exists(str("donate_button", 25)))

        field.performTextClearance()
        field.performTextInput("5")
        waitFor(str("donate_button", 5))
    }

    @Test
    fun donateRefusesZeroAndMoreThan100() {
        tab("tab_donate")
        val field = compose.onNode(hasSetTextAction())
        listOf("0", "101").forEach { amount ->
            field.performTextClearance()
            field.performTextInput(amount)
            waitFor(str("donate_amount_error"))
        }
        compose.onNode(hasText(str("donate_choose")) and hasClickAction()).assertIsNotEnabled()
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
