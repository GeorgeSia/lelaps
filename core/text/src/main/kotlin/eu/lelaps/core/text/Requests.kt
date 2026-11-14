package eu.lelaps.core.text

/**
 * Does the message ask the reader to do something a scam needs: pay, tap or log in, give a code or card,
 * call, reply, install, transfer (Phase 22)? Scams always ask; many normal messages do not.
 * Works on [TextNormalizer.normalize]d text (lower case, no accents, σ for ς).
 */
object Requests {
    /** Greek requests. Verb stems + "(τε|ε)" match the polite and the familiar form ("πληρώστε", "πλήρωσε"). */
    private val greek =
        anyOf(
            listOf(
                "πληρωσ",
                "εξοφλησ",
                "πατησ",
                "επιβεβαιωσ",
                "επαληθευσ",
                "ενημερωσ",
                "συμπληρωσ",
                "καταχωρ[ιη]σ",
                "στειλ",
                "καλεσ",
                "τηλεφωνησ",
                "κατεβασ",
                "εγκαταστησ",
                "ψηφισ",
                "καταθεσ",
                "απαντησ",
                "ακυρωσ",
                "ξεκλειδωσ",
                "διεκδικησ",
                "επενδυσ",
                "επικοινωνησ",
            ).map { "$it(τε|ε)" } +
                listOf(
                    "πληρωμη (εδω|τωρα|μεσω)",
                    "καταβαλ(ετε|ε)",
                    "κλικ",
                    "συνδεθ(ειτε|εισ)",
                    "πειτε",
                    "δωσ(τε|ε) (μου|μασ)",
                    "κανετε αιτηση",
                    "γραψ(τε|ε) μου",
                    "ανοιξ(τε|ε) το συνημμενο",
                    "μεταφορα",
                    "iban",
                    "στοιχεια (τησ )?καρτασ",
                    "αριθμο (τησ )?καρτασ",
                ),
        )
    private val greeklish =
        anyOf(
            listOf(
                "pliroste",
                "plirwste",
                "patiste",
                "steile",
                "steilte",
                "kante klik",
                "epivevaiwste",
                "epibebaiwste",
                "kaneis mia metafora",
                "metafora",
            ),
            words = true,
        )
    private val english =
        anyOf(
            listOf(
                "pay",
                "click",
                "tap",
                "log ?in",
                "sign ?in",
                "verify",
                "confirm",
                "call",
                "ring",
                "reply",
                "claim",
                "download",
                "install",
                "vote",
                "transfer",
                "deposit",
                "invest",
                "iban",
                "bank details",
                "update (your |the )?(details|card|payment|info|account)",
                "send (me|us|your)",
                "share (the |your )?code",
                "card (details|number)",
                "contact (our|us)",
            ),
            words = true,
        )

    /** Warnings that say "never share this code": typical of real one-time codes and bank notices. */
    private val neverShare =
        anyOf(
            listOf(
                "μην (τον |το )?(δωσετε|δωσεισ|μοιραστειτε|μοιραστεισ)",
                "δεν (σασ )?ζητ\\w* ποτε",
                "ποτε δεν (σασ )?ζητ",
                "never (ask|share)",
                "do not share",
                "don'?t share",
                "not even",
            ),
        )

    private fun anyOf(
        parts: List<String>,
        words: Boolean = false,
    ): Regex = Regex(parts.joinToString("|", if (words) "\\b(" else "(", if (words) ")\\b" else ")"))

    fun asksAction(normalized: String): Boolean =
        greek.containsMatchIn(normalized) ||
            greeklish.containsMatchIn(normalized) ||
            english.containsMatchIn(normalized)

    fun saysNeverShare(normalized: String): Boolean = neverShare.containsMatchIn(normalized)
}
