package eu.lelaps.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkTest {
    @Test
    fun `alert can open the suspicious messages list`() {
        assertEquals(DeepLink.SUSPICIOUS_MESSAGES, DeepLink.accept(DeepLink.SUSPICIOUS_MESSAGES))
    }

    @Test
    fun `any other route from outside is ignored (main screen is exported)`() {
        assertNull(DeepLink.accept("settings"))
        assertNull(DeepLink.accept("dns/advanced"))
        assertNull(DeepLink.accept(""))
        assertNull(DeepLink.accept(null))
    }
}
