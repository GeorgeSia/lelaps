package eu.lelaps.feature.messages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MessageKeyTest {
    private val pkg = "com.google.android.apps.messaging"

    @Test
    fun `a prepared message with the same old 32-bit number is another message`() {
        // Security check H3: this pair has the same (package + text).hashCode(); the scam was skipped.
        val harmless = "Hi! Your table for 2 is booked for 8pm tonight. Ref pvvqzds"
        val scam = "Final notice: pay the customs fee with gift card or bitcoin today https://parcel-fee.test/gr"
        assertEquals((pkg + harmless).hashCode(), (pkg + scam).hashCode())
        assertNotEquals(MessageKey.of(pkg, "6915550001", harmless), MessageKey.of(pkg, "6915550001", scam))
    }

    @Test
    fun `the same message twice is one message`() {
        assertEquals(MessageKey.of(pkg, "ACS", "Your parcel"), MessageKey.of(pkg, "ACS", "Your parcel"))
    }

    @Test
    fun `the same text from another sender or app is another message`() {
        assertNotEquals(MessageKey.of(pkg, "6915550001", "Pay now"), MessageKey.of(pkg, "6915550002", "Pay now"))
        assertNotEquals(MessageKey.of(pkg, "A", "Pay now"), MessageKey.of("com.whatsapp", "A", "Pay now"))
        // Field borders count: "ab" + "c" is not "a" + "bc".
        assertNotEquals(MessageKey.of(pkg, "ab", "c"), MessageKey.of(pkg, "a", "bc"))
    }
}
