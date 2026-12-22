package eu.lelaps.feature.messages

import eu.lelaps.core.text.MessageCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Security check L5: the text box laid out a 120,000-character share and froze Check for 5 seconds. */
class CheckInputTest {
    @Test
    fun `the text box gets only the part that is checked`() {
        val long = "a.".repeat(60_000)
        val shown = CheckInput.limit(long)
        assertEquals(CheckInput.MAX_CHARS, shown.length)
        assertTrue(long.startsWith(shown))
        assertTrue(CheckInput.isCut(long))
        // Incoming messages are checked in the background and may be longer.
        assertTrue(CheckInput.MAX_CHARS <= MessageCheck.MAX_CHARS)
    }

    @Test
    fun `normal texts stay as they are`() {
        val sms = "Your parcel is waiting: https://elta-paradosi.top/gr"
        assertEquals(sms, CheckInput.limit(sms))
        assertFalse(CheckInput.isCut(sms))
        assertFalse(CheckInput.isCut("x".repeat(CheckInput.MAX_CHARS)))
    }

    @Test
    fun `an emoji on the cut is not left half`() {
        val text = "x".repeat(CheckInput.MAX_CHARS - 1) + "\uD83D\uDE00" + "tail"
        val shown = CheckInput.limit(text)
        assertEquals(CheckInput.MAX_CHARS - 1, shown.length)
        assertFalse(shown.last().isHighSurrogate())
    }
}
