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

    /** Longer input is cut first, so the patterns below never work on huge text. */
    private const val MAX_INPUT = 1_000

    // Security check L7: other dashes, spaces, hidden letters and at signs let numbers and emails through.
    private val hidden =
        Regex("""[\p{Cf}\u034F\u115F\u1160\u17B4\u17B5\u180B-\u180F\u3164\uFE00-\uFE0F\uFFA0\x{E0100}-\x{E01EF}]""")
    private val spaces = Regex("""[\s\p{Z}]+""")
    private val dashes = Regex("""[\u2010-\u2015\u2212\uFE58\uFE63\uFF0D]""")
    private val atSigns = Regex("""[\uFE6B\uFF20]""")

    private val link = Regex("""(?i)\b[a-z][a-z0-9+.-]*://\S+""")
    private val email = Regex("""\S+@\S+""")
    private val ip6 = Regex("""\[?(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}]?""")
    private val ip4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val site = Regex("""(?i)\b(?:[\p{L}\p{N}_-]+\.)+\p{L}[\p{L}\p{N}_]+\b(?:[/?#]\S*)?""")
    private val code = Regex("""(?=[A-Za-z0-9+/_=-]*\d)(?=[A-Za-z0-9+/_=-]*[A-Za-z])[A-Za-z0-9+/_=-]{20,}""")
    private val masked = Regex("""\+?\p{Nd}*\*{2,}\p{Nd}*""")
    private val number = Regex("""\+?\p{Nd}[\p{Nd} \-().]{4,}\p{Nd}""")
    private const val MIN_NUMBER_DIGITS = 6
    private const val MIN_IP6_COLONS = 4

    fun text(raw: String): String {
        var s = hidden.replace(raw.take(MAX_INPUT), "")
        s = spaces.replace(s, " ").trim()
        s = dashes.replace(s, "-")
        s = atSigns.replace(s, "@")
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
        s = masked.replace(s, "[number]")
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
    /** How many times the same note came; [time] is the last one. */
    val repeats: Int = 1,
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

    /** The same note again is kept once, moved to the end with a count: a flood cannot push other notes out. */
    @Synchronized
    fun add(note: Note) {
        val i = notes.indexOfFirst { it.level == note.level && it.tag == note.tag && it.text == note.text }
        if (i >= 0) {
            val earlier = notes.removeAt(i)
            notes.addLast(note.copy(repeats = earlier.repeats + note.repeats))
            return
        }
        notes.addLast(note)
        while (notes.size > maxNotes) notes.removeFirst()
    }

    @Synchronized
    fun recent(now: Long): List<Note> = notes.filter { it.time >= now - keepMs }

    @Synchronized
    fun clear() = notes.clear()

    @Synchronized
    fun save(): String =
        notes.joinToString("\n") {
            "${it.time}\t${it.level.name}\t${it.tag}\t${it.repeats}\t${it.text}"
        }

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
        val p = line.split('\t', limit = 5)
        if (p.size != 5) return null
        val time = p[0].toLongOrNull() ?: return null
        val level = Log.Level.entries.firstOrNull { it.name == p[1] } ?: return null
        val repeats = p[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        return Note(time, level, p[2], p[4], repeats)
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
        val lines =
            notes.map { n ->
                "${time(n.time)} ${n.level.name.first()} ${n.tag}: ${n.text}" +
                    if (n.repeats > 1) " (${n.repeats} times)" else ""
            }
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
