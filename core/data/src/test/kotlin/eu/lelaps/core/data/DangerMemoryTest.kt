package eu.lelaps.core.data

import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.DangerMemory
import eu.lelaps.core.data.settings.HeldLink
import eu.lelaps.core.data.settings.OpenWarning
import org.junit.Assert.assertEquals
import org.junit.Test

class DangerMemoryTest {
    @Test
    fun `held sites end on time and can be released`() {
        var s = DangerMemory.hold(AppSettings(), listOf("a.info", "b.info"), now = 0, until = 100)
        assertEquals(setOf("a.info", "b.info"), s.heldNow(99))
        assertEquals(emptySet<String>(), s.heldNow(100))
        s = DangerMemory.release(s, "a.info")
        assertEquals(setOf("b.info"), s.heldNow(50))
    }

    @Test
    fun `holding again moves the end and drops ended entries`() {
        val old = AppSettings(heldLinks = listOf(HeldLink("gone.info", 10), HeldLink("a.info", 50)))
        val s = DangerMemory.hold(old, listOf("a.info"), now = 20, until = 300)
        assertEquals(listOf(HeldLink("a.info", 300)), s.heldLinks)
    }

    @Test
    fun `warnings are kept until seen or ended, newest last`() {
        var s = AppSettings()
        s = DangerMemory.warn(s, OpenWarning(1, "sms", "Bank", until = 10), now = 0)
        s = DangerMemory.warn(s, OpenWarning(2, "viber", "Shop", until = 100), now = 20)
        assertEquals(listOf(2L), s.openWarnings.map { it.id })
        s = DangerMemory.seen(s, listOf(2L))
        assertEquals(emptyList<OpenWarning>(), s.openWarnings)
    }
}
