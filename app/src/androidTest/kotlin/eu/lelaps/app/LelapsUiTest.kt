package eu.lelaps.app

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Base for emulator UI tests: starts the real app, finishes onboarding when a fresh install shows it,
 * and finds texts by resource name so tests work in Greek and English.
 */
abstract class LelapsUiTest {
    val compose: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> =
        createAndroidComposeRule<MainActivity>()

    /** Alerts allowed before the app starts, so no system dialog covers the screen. */
    @get:Rule
    val rules: TestRule = RuleChain.outerRule(GrantNotifications()).around(compose)

    @Before
    fun reachHome() {
        val next = str("common_next")
        val done = str("common_done")
        val home = str("tab_home")
        compose.waitUntil(TIMEOUT) { exists(next) || exists(home) }
        repeat(ONBOARDING_PAGES) {
            if (exists(next)) {
                compose.onNodeWithText(next).performClick()
                compose.waitForIdle()
            }
        }
        if (exists(done) && !exists(home)) compose.onNode(hasText(done) and hasClickAction()).performClick()
        compose.waitUntil(TIMEOUT) { exists(home) }
    }

    /** Text of a string resource of any module, in the language the app shows now. */
    fun str(
        name: String,
        vararg args: Any,
    ): String {
        val context: Context = compose.activity
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        check(id != 0) { "no string $name" }
        return context.getString(id, *args)
    }

    fun exists(text: String): Boolean = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** True if the screen's list holds [text], scrolling to it (lazy lists draw only what is visible). */
    fun inList(text: String): Boolean =
        exists(text) ||
            runCatching {
                compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
            }.isSuccess

    fun waitFor(text: String) = compose.waitUntil(TIMEOUT) { exists(text) }

    fun tab(name: String) {
        compose.onNode(
            hasText(str(name)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
        ).performClick()
        compose.waitForIdle()
    }

    fun openSettings() {
        compose.onNodeWithContentDescription(str("settings_title")).performClick()
        waitFor(str("lang_en"))
    }

    /** Scrolls the screen until [text] is shown (works for plain and lazy lists). */
    fun scrollTo(text: String): SemanticsNodeInteraction {
        if (!exists(text)) compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        return compose.onAllNodesWithText(text).onFirst().performScrollTo()
    }

    companion object {
        const val TIMEOUT = 10_000L
        private const val ONBOARDING_PAGES = 5
    }
}

private class GrantNotifications : TestRule {
    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        object : Statement() {
            override fun evaluate() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val instrumentation = InstrumentationRegistry.getInstrumentation()
                    instrumentation.uiAutomation.grantRuntimePermission(
                        instrumentation.targetContext.packageName,
                        Manifest.permission.POST_NOTIFICATIONS,
                    )
                }
                base.evaluate()
            }
        }
}
