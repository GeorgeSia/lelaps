package eu.lelaps.core.common

/**
 * Phase 31: the optional diagnostic report for feedback. Lelaps keeps its own technical notes (never other apps'
 * logs) for a few days on the phone, and the user decides to send them with feedback after seeing them.
 *
 * Log lines never hold user data (see [Log]). [Scrub] is a second safety net: it removes anything that looks like a
 * number, email, web address, site name, IP address or long code, in case a line ever breaks that rule.
 */
object Scrub {
    const val MAX_LINE = 300

    private val link = Regex("""(?i)\b[a-z][a-z0-9+.-]*://\S+""")
    private val email = Regex("""\S+@\S+""")
    private val ip6 = Regex("""\[?(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}]?""")
    private val ip4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val site = Regex("""(?i)\b(?:[\p{L}0-9-]+\.)+\p{L}{2,}\b""")
    private val code = Regex("""(?=[A-Za-z0-9+/_=-]*\d)(?=[A-Za-z0-9+/_=-]*[A-Za-z])[A-Za-z0-9+/_=-]{20,}""")
    private val number = Regex("""\+?\d[\d \-().]{4,}\d""")
    private const val MIN_NUMBER_DIGITS = 6
    private const val MIN_IP6_COLONS = 4

    fun text(raw: String): String {
        var s = raw.replace(Regex("""\s+"""), " ").trim()
        s = link.replace(s, "[link]")
        s = email.replace(s, "[email]")
        s =
            ip6.replace(s) { m ->
                if ("::" in m.value ||
                    m.value.count { it == ':' } >= MIN_IP6_COLONS
                ) {
                    "[ip]"
                } else {
                    m.value
                }
            }
        s = ip4.replace(s, "[ip]")
        s = site.replace(s, "[site]")
        s = code.replace(s, "[code]")
        s = number.replace(s) { m -> if (m.value.count(Char::isDigit) >= MIN_NUMBER_DIGITS) "[number]" else m.value }
        return s.take(MAX_LINE)
    }
}

/** One technical note: when, how serious, which part of Lelaps, what happened (already scrubbed). */
data class Note(
    val time: Long,
    val level: Log.Level,
    val tag: String,
    val text: String,
) {
    companion object {
        private const val FRAMES = 3

        /** An error adds only its kind and where in Lelaps' code it happened: its message can hold user data. */
        fun of(
            time: Long,
            level: Log.Level,
            tag: String,
            message: String,
            error: Throwable?,
        ): Note {
            val place =
                error?.let { e ->
                    val ours = e.stackTrace.filter { it.className.startsWith("eu.lelaps.") }
                    val frames = (ours.ifEmpty { e.stackTrace.toList() }).take(FRAMES)
                    val where =
                        frames.joinToString(" < ") {
                            "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
                        }
                    " · ${e.javaClass.simpleName}" + if (where.isEmpty()) "" else " at $where"
                }.orEmpty()
            val text = (Scrub.text(message) + place.replace(Regex("""\s+"""), " ")).take(Scrub.MAX_LINE)
            return Note(time, level, Scrub.text(tag).take(TAG_MAX), text)
        }

        private const val TAG_MAX = 40
    }
}

/** The last notes of the last few days. Thread-safe. */
class NoteBook(
    private val maxNotes: Int = MAX_NOTES,
    private val keepMs: Long = KEEP_MS,
) {
    private val notes = ArrayDeque<Note>()

    @Synchronized
    fun add(note: Note) {
        notes.addLast(note)
        while (notes.size > maxNotes) notes.removeFirst()
    }

    @Synchronized
    fun recent(now: Long): List<Note> = notes.filter { it.time >= now - keepMs }

    @Synchronized
    fun clear() = notes.clear()

    @Synchronized
    fun save(): String = notes.joinToString("\n") { "${it.time}\t${it.level.name}\t${it.tag}\t${it.text}" }

    /** Reads what [save] wrote; skips broken lines and notes older than [keepMs]. */
    @Synchronized
    fun load(
        text: String,
        now: Long,
    ) {
        notes.clear()
        text.lineSequence().mapNotNull(::parse).filter { it.time >= now - keepMs }.forEach(::add)
    }

    private fun parse(line: String): Note? {
        val p = line.split('\t', limit = 4)
        if (p.size != 4) return null
        val time = p[0].toLongOrNull() ?: return null
        val level = Log.Level.entries.firstOrNull { it.name == p[1] } ?: return null
        return Note(time, level, p[2], p[3])
    }

    companion object {
        const val MAX_NOTES = 300
        const val KEEP_DAYS = 3
        const val KEEP_MS = KEEP_DAYS * 24 * 60 * 60 * 1000L
    }
}

/** The report text: [header] lines (settings, versions), then the newest notes that fit in [MAX_CHARS]. */
object ReportText {
    const val MAX_CHARS = 12_000

    fun build(
        header: List<String>,
        notes: List<Note>,
        time: (Long) -> String,
    ): String {
        val head = header.joinToString("\n") + "\n\nTechnical notes (last ${NoteBook.KEEP_DAYS} days, newest last):\n"
        val lines = notes.map { "${time(it.time)} ${it.level.name.first()} ${it.tag}: ${it.text}" }
        val kept = ArrayDeque<String>()
        var size = head.length
        for (line in lines.asReversed()) {
            if (size + line.length + 1 > MAX_CHARS) break
            kept.addFirst(line)
            size += line.length + 1
        }
        return (head + if (kept.isEmpty()) "(none)" else kept.joinToString("\n")).take(MAX_CHARS)
    }
}
