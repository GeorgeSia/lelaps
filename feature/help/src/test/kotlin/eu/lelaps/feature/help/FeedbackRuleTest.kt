package eu.lelaps.feature.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackRuleTest {
    @Test
    fun `a normal message passes`() {
        assertNull(FeedbackRule.problem("The call check works well", ""))
    }

    @Test
    fun `an empty or tiny message is refused`() {
        assertEquals(FeedbackRule.Problem.TOO_SHORT, FeedbackRule.problem("  ok ", ""))
    }

    @Test
    fun `a very long message is refused`() {
        assertEquals(FeedbackRule.Problem.TOO_LONG, FeedbackRule.problem("a".repeat(FeedbackRule.MAX_CHARS + 1), ""))
    }

    @Test
    fun `the email is optional but must look like an email`() {
        assertNull(FeedbackRule.problem("Hello there", "maria@example.gr"))
        assertEquals(FeedbackRule.Problem.BAD_EMAIL, FeedbackRule.problem("Hello there", "maria@"))
        assertEquals(FeedbackRule.Problem.BAD_EMAIL, FeedbackRule.problem("Hello there", "a@b.gr\nBcc: x@y.z"))
    }

    @Test
    fun `device info is one short line`() {
        assertEquals(
            "Lelaps 1.0.0 · Android 16 (API 36) · samsung SM-F926B",
            FeedbackRule.deviceInfo("1.0.0", "16", 36, "samsung", "SM-F926B"),
        )
    }

    @Test
    fun `payload has only what the user gave`() {
        val json = FeedbackRule.payload("Γεια σας \"Lelaps\"\nline 2", email = "", device = null)
        assertEquals("{\"message\":\"Γεια σας \\\"Lelaps\\\"\\nline 2\"}", json)
    }

    @Test
    fun `payload adds email and device when given`() {
        val json = FeedbackRule.payload("Hello there", email = " maria@example.gr ", device = "Lelaps 1.0.0")
        assertTrue(json.contains("\"email\":\"maria@example.gr\""))
        assertTrue(json.contains("\"device\":\"Lelaps 1.0.0\""))
        assertFalse(json.contains("\n"))
    }

    @Test
    fun `email body for the email app has the message and the device line`() {
        assertEquals("Hello there\n\n—\nLelaps 1.0.0", FeedbackRule.mailBody("Hello there", "Lelaps 1.0.0"))
        assertEquals("Hello there", FeedbackRule.mailBody("Hello there", null))
    }

    @Test
    fun `payload adds the diagnostic report only when the user adds it`() {
        val report = "Lelaps diagnostic report\nwebsite protection: on"
        val json = FeedbackRule.payload("Hello there", email = "", device = null, diagnostics = report)
        assertTrue(json.contains("\"diagnostics\":\"Lelaps diagnostic report\\nwebsite protection: on\""))
        assertFalse(FeedbackRule.payload("Hello there", email = "", device = null).contains("diagnostics"))
    }

    @Test
    fun `email fallback carries the same report`() {
        assertEquals(
            "Hello there\n\n—\nLelaps 1.0.0\n\n—\nreport",
            FeedbackRule.mailBody("Hello there", "Lelaps 1.0.0", "report"),
        )
    }
}
