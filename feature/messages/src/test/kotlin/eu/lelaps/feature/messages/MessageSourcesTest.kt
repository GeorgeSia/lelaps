package eu.lelaps.feature.messages

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageSourcesTest {
    private val listed = setOf("com.whatsapp", "com.microsoft.office.outlook")

    @Test
    fun `apps on the list are always checked`() {
        assertTrue(MessageSources.accept("com.whatsapp", listed, category = null, chatLayout = false, ongoing = false))
    }

    @Test
    fun `any app that marks its notification as an email or a message is checked too`() {
        assertTrue(
            MessageSources.accept("com.new.mail", listed, category = "email", chatLayout = false, ongoing = false),
        )
        assertTrue(MessageSources.accept("com.new.chat", listed, category = "msg", chatLayout = false, ongoing = false))
        assertTrue(MessageSources.accept("com.new.chat", listed, category = null, chatLayout = true, ongoing = false))
    }

    @Test
    fun `other notifications of unknown apps are not read`() {
        assertFalse(MessageSources.accept("com.shop", listed, category = "promo", chatLayout = false, ongoing = false))
        assertFalse(MessageSources.accept("com.shop", listed, category = null, chatLayout = false, ongoing = false))
    }

    @Test
    fun `ongoing notifications of unknown apps are not messages (calls, music, uploads)`() {
        assertFalse(MessageSources.accept("com.voip", listed, category = "msg", chatLayout = true, ongoing = true))
    }
}
