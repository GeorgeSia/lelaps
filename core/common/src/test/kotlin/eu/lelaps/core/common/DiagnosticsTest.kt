package eu.lelaps.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test
    fun `scrub removes numbers, emails, links, sites, addresses and codes`() {
        val dirty =
            "call +30 691 234 5678 or 6912345678 from mama@example.gr, open https://eurobank-verify.test/login?a=1 " +
                "and www.syphf.info and prize.com.gr at 192.168.1.30 [2001:db8::1] key AbCdEf0123456789XyZ0123456789"
        val clean = Scrub.text(dirty)
        listOf(
            "691",
            "6912345678",
            "mama",
            "example",
            "eurobank",
            "login",
            "syphf",
            "prize",
            "192.168",
            "2001",
            "AbCdEf",
        )
            .forEach { assertFalse("$it in $clean", clean.contains(it)) }
        assertTrue(clean.contains("[number]"))
        assertTrue(clean.contains("[email]"))
        assertTrue(clean.contains("[link]"))
        assertTrue(clean.contains("[site]"))
        assertTrue(clean.contains("[ip]"))
        assertTrue(clean.contains("[code]"))
    }

    @Test
    fun `scrub sees numbers and emails written with other dashes, spaces, hidden letters and at signs`() {
        // Security check L7: these let a number or an email through.
        val dirty =
            "call 691\u2013234\u20135678, 692\u2014234\u2014567, \u2212693 234 5678, 694\u00A0234\u00A05678, " +
                "695\u202F234\u202F5678, 696\u2007234\u20075678, 697\u2009234\u20095678, 698\u200B234\u200B5678, " +
                "699\u00AD234\u00AD5678 or write to mama\uFF20example.gr or papa\uFE6Bexample.gr"
        val clean = Scrub.text(dirty)
        listOf("234", "5678", "567", "mama", "papa", "example").forEach {
            assertFalse("$it in $clean", clean.contains(it))
        }
        assertEquals(9, Regex("""\[number]""").findAll(clean).count())
        assertEquals(2, Regex("""\[email]""").findAll(clean).count())
    }

    @Test
    fun `scrub keeps ordinary technical words`() {
        val line = "dangerous message: 1 site(s) stopped for 7 days; API 34, version 1.2.2, took 250 ms"
        assertEquals(line, Scrub.text(line))
    }

    @Test
    fun `scrub keeps one short line`() {
        val clean = Scrub.text("a\nb\r\nc" + "x".repeat(1000))
        assertFalse(clean.contains('\n'))
        assertTrue(clean.length <= Scrub.MAX_LINE)
    }

    @Test
    fun `an error keeps its kind and place, never its message`() {
        val error = SecurityException("no access to content://com.android.contacts/contacts/42 for 6912345678")
        val note = Note.of(1_000, Log.Level.WARN, "Calls", "contacts not readable", error)
        assertTrue(note.text.startsWith("contacts not readable · SecurityException"))
        assertFalse(note.text.contains("6912345678"))
        assertFalse(note.text.contains("contacts/42"))
        assertTrue(note.text.contains("DiagnosticsTest."))
    }

    @Test
    fun `the notebook keeps 3 days and at most its size`() {
        val book = NoteBook(maxNotes = 3)
        book.add(Note.of(0, Log.Level.INFO, "A", "old", null))
        (1..4).forEach { book.add(Note.of(4 * day + it, Log.Level.WARN, "B", "new $it", null)) }
        assertEquals(listOf("new 2", "new 3", "new 4"), book.recent(4 * day + 10).map { it.text })
        assertEquals(emptyList<Note>(), book.recent(8 * day))
    }

    @Test
    fun `notes survive saving and loading, broken lines are skipped`() {
        val book = NoteBook()
        book.add(Note.of(5, Log.Level.ERROR, "Dns", "tab\there", null))
        val copy = NoteBook()
        copy.load(book.save() + "\nnot a note\n", now = 10)
        assertEquals(book.recent(10), copy.recent(10))
    }

    @Test
    fun `the report keeps the newest notes within its size`() {
        val notes =
            (1..500).map {
                Note.of(it.toLong(), Log.Level.WARN, "T", "note number $it " + "z".repeat(60), null)
            }
        val text = ReportText.build(listOf("Lelaps diagnostic report"), notes) { "t$it" }
        assertTrue(text.length <= ReportText.MAX_CHARS)
        assertTrue(text.contains("note number 500"))
        assertFalse(text.contains("note number 1 "))
        assertTrue(text.startsWith("Lelaps diagnostic report"))
    }

    @Test
    fun `a repeated note is kept once with a count, so it cannot push the others out`() {
        val book = NoteBook(maxNotes = 3)
        book.add(Note.of(1, Log.Level.INFO, "Vpn", "started", null))
        (2..50L).forEach { t ->
            book.add(Note.of(t, Log.Level.WARN, "Dns", "upstream failed", null))
            book.add(Note.of(t, Log.Level.WARN, "Dns", "retry", null))
        }
        val notes = book.recent(60)
        assertEquals(listOf("started", "upstream failed", "retry"), notes.map { it.text })
        assertEquals(listOf(1, 49, 49), notes.map { it.repeats })
        assertEquals(50L, notes.last().time)
        val copy = NoteBook()
        copy.load(book.save(), now = 60)
        assertEquals(notes, copy.recent(60))
        assertTrue(ReportText.build(emptyList(), notes) { "t" }.contains("retry (49 times)"))
    }

    @Test
    fun `scrub also catches app names, masked and other-script numbers, and paths`() {
        val clean = Scrub.text("from com.my_bank.app2 call +30******78 or ٠٦٩١٢٣٤٥٦٧ see bank.com/login?token=x")
        listOf("my_bank", "app2", "78", "٦٩١", "login", "token").forEach {
            assertFalse("$it in $clean", clean.contains(it))
        }
    }

    @Test
    fun `scrub is quick on a huge line`() {
        val start = System.nanoTime()
        Scrub.text("a".repeat(200_000) + "-" + "b1".repeat(50_000))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    }
}
