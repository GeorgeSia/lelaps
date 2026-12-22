package eu.lelaps.feature.messages

import eu.lelaps.core.text.MessageCheck

/**
 * Security check L5: a 120,000-character share froze Check for 5 seconds while the text box laid it out, and the
 * result ended up far below it. Only the first [MessageCheck.MAX_CHARS] characters are checked, so the text box
 * gets only those.
 */
internal object CheckInput {
    fun isCut(text: String): Boolean = text.length > MessageCheck.MAX_CHARS

    fun limit(text: String): String {
        if (!isCut(text)) return text
        val cut = text.take(MessageCheck.MAX_CHARS)
        // Never leave half of an emoji or another two-part character at the end.
        return if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }
}
