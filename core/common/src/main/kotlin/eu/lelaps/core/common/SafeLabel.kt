package eu.lelaps.core.common

/**
 * An app name made safe for an alert: the app's maker chooses it, so it could hold new lines, direction
 * marks or a long text that looks like a Lelaps message (Phase 32 review M8).
 */
object SafeLabel {
    const val MAX = 40

    fun of(
        label: String,
        max: Int = MAX,
    ): String {
        val clean =
            label
                .map { c ->
                    if (Character.getType(c).toByte() in HIDDEN) ' ' else c
                }.joinToString("")
                .replace(SPACES, " ")
                .trim()
        return if (clean.length <= max) clean else clean.take(max).trimEnd() + "\u2026"
    }

    private val SPACES = Regex("\\s+")
    private val HIDDEN =
        setOf(Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR)
}
