package eu.lelaps.core.lists

/**
 * Entries of the app lists (Phase 32): an app's package name or the hash of one of its signing certificates.
 * Stored hashed like domains, so a list file is a plain [HashSetFile].
 */
object AppKeys {
    private val packageName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val sha1 = Regex("[0-9a-f]{40}")
    private val sha256 = Regex("[0-9a-f]{64}")

    fun pkg(name: String): String? = name.trim().takeIf { packageName.matches(it) }?.let { "pkg:$it" }

    fun cert1(hex: String): String? = hex.clean().takeIf { sha1.matches(it) }?.let { "cert1:$it" }

    fun cert256(hex: String): String? = hex.clean().takeIf { sha256.matches(it) }?.let { "cert256:$it" }

    /** A ready key from a text file ("pkg:…", "cert1:…", "cert256:…"), checked; null if not valid. */
    fun parse(line: String): String? {
        val s = line.trim()
        return when {
            s.startsWith("pkg:") -> pkg(s.removePrefix("pkg:"))
            s.startsWith("cert1:") -> cert1(s.removePrefix("cert1:"))
            s.startsWith("cert256:") -> cert256(s.removePrefix("cert256:"))
            else -> null
        }
    }

    /** "AB:CD:…" or "abcd…" → "abcd…". */
    private fun String.clean() = trim().replace(":", "").lowercase()
}
