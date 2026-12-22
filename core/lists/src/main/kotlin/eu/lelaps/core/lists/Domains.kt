package eu.lelaps.core.lists

import java.net.IDN
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Domain name helpers. All lists store normalized names. */
object Domains {
    private val label = Regex("^[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?$")

    /**
     * Lower case, no trailing dot, IDN to ASCII (punycode). Returns null if not a valid host name
     * (IP addresses, single labels and "localhost" are not domains).
     */
    fun normalize(raw: String): String? {
        var d = raw.trim().trimEnd('.').lowercase()
        if (d.startsWith("*.")) d = d.removePrefix("*.")
        if (d.isEmpty() || d.length > 253) return null
        if (d.any { it.code > 127 }) {
            d =
                try {
                    IDN.toASCII(d, IDN.ALLOW_UNASSIGNED).lowercase()
                } catch (_: IllegalArgumentException) {
                    return null
                }
        }
        val labels = d.split('.')
        if (labels.size < 2) return null
        if (labels.all { part -> part.all { it.isDigit() } }) return null
        if (!labels.all { label.matches(it) }) return null
        if (labels.last().all { it.isDigit() }) return null
        return d
    }

    /**
     * The name itself if valid, else its longest valid parent: "-x.site.com", "a!b.site.com" or a label over
     * 63 letters still belong to "site.com". Security check M2: such names were not matched at all, while
     * scam sites can answer them and some browsers open them. Null when no parent is valid.
     */
    fun normalizeOrParent(raw: String): String? {
        normalize(raw)?.let { return it }
        var d = raw.trim().trimEnd('.').lowercase()
        while (true) {
            val dot = d.indexOf('.')
            if (dot < 0) return null
            d = d.substring(dot + 1)
            normalize(d)?.let { return it }
        }
    }

    /** "a.b.example.com" -> ["a.b.example.com", "b.example.com", "example.com"] (no bare TLD). */
    fun withParents(domain: String): List<String> {
        val out = ArrayList<String>(4)
        var current = domain
        while (true) {
            out += current
            val dot = current.indexOf('.')
            if (dot < 0) break
            val rest = current.substring(dot + 1)
            if (!rest.contains('.')) break
            current = rest
        }
        return out
    }

    /** Stable 64-bit hash: first 8 bytes of SHA-256 of the normalized name. Same on build PC and phone. */
    fun hash(normalized: String): Long {
        val digest = sha256.get()
        digest.reset()
        val bytes = digest.digest(normalized.toByteArray(Charsets.US_ASCII))
        return ByteBuffer.wrap(bytes, 0, 8).long
    }

    /** Two 64-bit hashes for Bloom filters. */
    internal fun hash2(normalized: String): Pair<Long, Long> {
        val digest = sha256.get()
        digest.reset()
        val bytes = digest.digest(normalized.toByteArray(Charsets.US_ASCII))
        val buf = ByteBuffer.wrap(bytes)
        return buf.long to buf.long
    }

    private val sha256 = ThreadLocal.withInitial { MessageDigest.getInstance("SHA-256") }
}

/**
 * Parses blocklist text in common formats:
 * plain domains, hosts files ("0.0.0.0 example.com"), Adblock ("||example.com^"), wildcards ("*.example.com").
 * Comments (#, !) and invalid lines are skipped. Allow rules ("@@") are returned separately.
 */
object ListParser {
    data class Parsed(
        val blocked: Set<String>,
        val allowed: Set<String>,
        val skipped: Int,
    )

    private val hostsPrefix = Regex("^(0\\.0\\.0\\.0|127\\.0\\.0\\.1|::1?|::)\\s+")

    fun parse(lines: Sequence<String>): Parsed {
        val blocked = HashSet<String>()
        val allowed = HashSet<String>()
        var skipped = 0
        for (raw in lines) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) continue
            val allow = line.startsWith("@@")
            val domain = extract(if (allow) line.removePrefix("@@") else line)
            if (domain == null) {
                skipped++
                continue
            }
            if (allow) allowed += domain else blocked += domain
        }
        return Parsed(blocked, allowed, skipped)
    }

    fun parse(text: String): Parsed = parse(text.lineSequence())

    private fun extract(line: String): String? {
        var s = line
        if (s.startsWith("||")) {
            s = s.removePrefix("||")
            val end = s.indexOfFirst { it == '^' || it == '/' || it == '$' }
            if (end >= 0) {
                // Rules with options or paths cannot be expressed as DNS blocks, except plain "^".
                if (s[end] != '^' || end != s.length - 1) return null
                s = s.substring(0, end)
            }
        } else {
            s = s.replace(hostsPrefix, "")
            if (s.contains(' ') || s.contains('\t')) s = s.split(Regex("\\s+")).first()
        }
        if (s.contains('/') || s.contains('*') && !s.startsWith("*.")) return null
        return Domains.normalize(s)
    }
}
