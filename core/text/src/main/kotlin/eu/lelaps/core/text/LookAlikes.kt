package eu.lelaps.core.text

import java.text.Normalizer

/** Code points below this (Latin, Greek, Cyrillic) are looked up in tables made once. */
private const val TABLE_SIZE = 0x0530

/**
 * Security check 2026-12-22 (H2). Scammers hide key words from checks in two ways:
 * - characters people cannot see: a zero-width space or a soft hyphen inside a word;
 * - different characters that look the same: full-width "ｐａｙ", styled or circled letters.
 *
 * [reveal] removes the first kind and turns the second kind into plain letters.
 */
internal object HiddenText {
    /** Characters that show nothing but are not format characters: fillers, blank braille, inherent vowels. */
    private val blankLetters = setOf(0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x2800, 0x3164, 0xFFA0)

    /** Dotless and other Latin letters that look like plain ones and have no compatibility form. */
    private val latinLookAlikes = mapOf(0x0131 to "i", 0x0237 to "j", 0x0251 to "a", 0x0261 to "g", 0x0269 to "i")

    private fun isInvisible(cp: Int): Boolean =
        Character.getType(cp) == Character.FORMAT.toInt() ||
            cp in blankLetters ||
            cp in 0xFE00..0xFE0F ||
            cp in 0xE0100..0xE01EF

    fun reveal(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp < TABLE_SIZE -> plainTable[cp]?.let { out.append(it) }
                !isInvisible(cp) -> out.append(plain(cp))
            }
        }
        return out.toString()
    }

    /**
     * [plain] for Latin, Greek and Cyrillic (most messages), or null for an invisible character. Worked out once:
     * one Normalizer call per letter made every message check twice as slow.
     */
    private val plainTable: Array<String?> = Array(TABLE_SIZE) { cp -> if (isInvisible(cp)) null else plain(cp) }

    private fun plain(cp: Int): String {
        val s = String(Character.toChars(cp))
        latinLookAlikes[cp]?.let { return it }
        if (!Character.isLetterOrDigit(cp) && Character.getType(cp) != Character.OTHER_SYMBOL.toInt()) return s
        val folded = Normalizer.normalize(s, Normalizer.Form.NFKC)
        return if (folded != s && folded.isNotEmpty() && folded.all { it.isLetterOrDigit() }) folded else s
    }

    /**
     * An invisible character between two letters of the Latin, Greek or Cyrillic alphabets: a word cut in two
     * on purpose. Joiners between emoji or in other alphabets (Persian, Indian) are normal writing.
     */
    fun insideWords(text: String): Boolean {
        var before: Int? = null
        var hiddenSince = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (isInvisible(cp)) {
                hiddenSince = true
                continue
            }
            if (hiddenSince && before != null && Scripts.isAlphabetLetter(before) && Scripts.isAlphabetLetter(cp)) {
                return true
            }
            before = cp
            hiddenSince = false
        }
        return false
    }
}

/**
 * Letters from another alphabet that look like letters of the word's own alphabet: Cyrillic "і" in "gіft",
 * Latin "o" in "τo". In a word that mixes Latin, Greek and Cyrillic, [fold] turns such letters into the word's
 * main alphabet. Words in one alphabet never change. Works on lower-case text without accents.
 */
internal object Scripts {
    private enum class Script { LATIN, GREEK, CYRILLIC }

    private val toLatin =
        pairs(
            "аa вb еe кk мm нh оo пn рp сc тt уy хx ьb іi јj ѕs һh ԁd ԛq ԝw ӏl үy ѵv " +
                "αa βb γy εe ηn ιi κk μu νv οo ρp τt υu χx ωw",
        )
    private val toGreek =
        pairs("aα bβ eε iι kκ nη oο pρ tτ uυ vν wω xχ yγ аα вβ гγ еε іι кκ лλ оο пπ рρ тτ уγ фφ хχ")
    private val toCyrillic =
        pairs("aа cс eе iі jј kк mм nп oо pр sѕ tт xх yу αа βв γу εе ιі κк λл οо πп ρр τт φф χх")

    /** "аa вb": each pair is a letter and the letter it looks like. */
    private fun pairs(list: String): Map<Char, Char> = list.split(' ').associate { it[0] to it[1] }

    private fun scriptOf(cp: Int): Script? = if (cp < TABLE_SIZE) scriptTable[cp] else scriptOfAny(cp)

    private fun scriptOfAny(cp: Int): Script? =
        when (Character.UnicodeScript.of(cp)) {
            Character.UnicodeScript.LATIN -> Script.LATIN
            Character.UnicodeScript.GREEK -> Script.GREEK
            Character.UnicodeScript.CYRILLIC -> Script.CYRILLIC
            else -> null
        }

    /** [scriptOfAny] for the letters of most messages, worked out once. */
    private val scriptTable: Array<Script?> = Array(TABLE_SIZE) { scriptOfAny(it) }

    fun isAlphabetLetter(cp: Int): Boolean = Character.isLetter(cp) && scriptOf(cp) != null

    /**
     * A look-alike letter that [fold] would change, anywhere but at the start of a word. People often type the
     * first letter in the other keyboard layout ("Eάν" with a Latin E, seen in a real shop newsletter): a slip,
     * not a trick. [fold] still reads such a word right for the checks.
     */
    fun disguises(text: String): Boolean {
        val folded = fold(text)
        if (folded == text) return false
        return text.indices.any { i -> folded[i] != text[i] && i > 0 && text[i - 1].isLetter() }
    }

    fun fold(text: String): String {
        if (text.none { it.isLetter() && it.code > LAST_ASCII }) return text
        val main = mainScript(text)
        val out = StringBuilder(text)
        var start = 0
        while (start < text.length) {
            if (!text[start].isLetter()) {
                start++
                continue
            }
            var end = start
            while (end < text.length && text[end].isLetter()) end++
            foldWord(text, start, end, main, out)
            start = end
        }
        return out.toString()
    }

    private fun foldWord(
        text: String,
        start: Int,
        end: Int,
        main: Script,
        out: StringBuilder,
    ) {
        val counts = IntArray(Script.entries.size)
        for (i in start until end) scriptOf(text[i].code)?.let { counts[it.ordinal]++ }
        if (counts.count { it > 0 } < 2) return
        val most = counts.max()
        val target = Script.entries.filter { counts[it.ordinal] == most }.let { if (main in it) main else it.first() }
        val map =
            when (target) {
                Script.LATIN -> toLatin
                Script.GREEK -> toGreek
                Script.CYRILLIC -> toCyrillic
            }
        for (i in start until end) {
            val c = text[i]
            if (scriptOf(c.code) != target) map[c]?.let { out.setCharAt(i, it) }
        }
    }

    private fun mainScript(text: String): Script {
        val counts = IntArray(Script.entries.size)
        text.forEach { c -> if (c.isLetter()) scriptOf(c.code)?.let { counts[it.ordinal]++ } }
        return Script.entries.maxBy { counts[it.ordinal] }
    }

    private const val LAST_ASCII = 0x7F
}
