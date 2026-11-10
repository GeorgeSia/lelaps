package eu.lelaps.core.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.text.textRes
import eu.lelaps.core.ui.theme.LelapsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class AlertCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `shows title body and runs action`() {
        var clicks = 0
        compose.setContent {
            LelapsTheme {
                AlertCard(
                    level = RiskLevel.DANGER,
                    title = "Dangerous link",
                    body = "Known scam site",
                    actionLabel = "Do not tap",
                    onAction = { clicks++ },
                )
            }
        }
        compose.onNodeWithText("Dangerous link").assertIsDisplayed()
        compose.onNodeWithText("Known scam site").assertIsDisplayed()
        compose.onNodeWithText("Do not tap").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `every reason and action has english text`() {
        val res = RuntimeEnvironment.getApplication().resources
        ReasonCode.entries.forEach { assertNotNull(res.getString(it.textRes())) }
        UserAction.entries.mapNotNull { it.textRes() }.forEach { assertNotNull(res.getString(it)) }
    }

    @Test
    @Config(qualifiers = "el")
    fun `greek texts load`() {
        val res = RuntimeEnvironment.getApplication().resources
        assertEquals("Κίνδυνος", res.getString(R.string.level_danger))
    }
}
