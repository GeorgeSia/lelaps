package eu.lelaps.feature.messages

/**
 * Security check L5: a 120,000-character share froze Check for 5 seconds while the text box laid it out, and the
 * result ended up far below it. Check shows and checks only the first [MAX_CHARS] characters.
 */
internal object CheckInput {
    /**
     * Far longer than any SMS, chat message or scam email. A text box with 20,000 characters and no spaces still
     * froze for 3 seconds on the emulator; 10,000 take half a second. Messages checked in the background keep
     * [eu.lelaps.core.text.MessageCheck.MAX_CHARS].
     */
    const val MAX_CHARS = 10_000

    fun isCut(text: String): Boolean = text.length > MAX_CHARS

    fun limit(text: String): String {
        if (!isCut(text)) return text
        val cut = text.take(MAX_CHARS)
        // Never leave half of an emoji or another two-part character at the end.
        return if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }
}
