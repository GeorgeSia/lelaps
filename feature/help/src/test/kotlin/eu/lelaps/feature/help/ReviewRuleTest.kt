package eu.lelaps.feature.help

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRuleTest {
    private val day = 24 * 60 * 60 * 1000L
    private val installed = 1_000_000_000_000L

    @Test
    fun `asks after two weeks of use`() {
        assertTrue(ReviewRule.shouldAsk(installed, installed + 14 * day, alreadyAsked = false, lastDangerAt = 0))
    }

    @Test
    fun `does not ask in the first two weeks`() {
        assertFalse(ReviewRule.shouldAsk(installed, installed + 13 * day, alreadyAsked = false, lastDangerAt = 0))
    }

    @Test
    fun `asks only once`() {
        assertFalse(ReviewRule.shouldAsk(installed, installed + 30 * day, alreadyAsked = true, lastDangerAt = 0))
    }

    @Test
    fun `never within a day of a danger alert`() {
        val now = installed + 30 * day
        assertFalse(
            ReviewRule.shouldAsk(installed, now, alreadyAsked = false, lastDangerAt = now - 2 * 60 * 60 * 1000L),
        )
        assertTrue(ReviewRule.shouldAsk(installed, now, alreadyAsked = false, lastDangerAt = now - day - 1))
    }
}
