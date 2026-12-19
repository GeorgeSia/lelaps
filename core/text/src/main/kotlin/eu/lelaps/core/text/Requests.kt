package eu.lelaps.core.text

/**
 * Does the message ask the reader to do something (Phase 22)? Scams always ask; many normal messages do not.
 * Two kinds:
 * - sensitive: pay, tap / log in / verify, give a code, card or IBAN, install, transfer, invest;
 * - everyday: call, reply, vote, write back, get in touch (friends ask this all the time).
 * Works on [TextNormalizer.normalize]d text (lower case, no accents, σ for ς).
 */
object Requests {
    /**
     * Not right after an object pronoun: "μας ενημέρωσε" (… informed us) tells what happened, while the same
     * spelling alone is the command "ενημέρωσε" (update!). "να μας ενημερώσετε" (please let us know) still asks.
     * Same text as in the Greek pack's courier pattern.
     */
    private const val NOT_AFTER_PRONOUN = "(?<!(?:^|[^\\p{L}])(?<!να )(?:μασ|σασ|με|σε|τον|τουσ|τησ|του|μου|σου|τισ) )"

    /** Greek verb stems; "(τε|ε)" matches the polite and the familiar form ("πληρώστε", "πλήρωσε"). */
    private val greekSensitive =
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
                "κατεβασ",
                "εγκαταστησ",
                "καταθεσ",
                "ακυρωσ",
                "ξεκλειδωσ",
                "διεκδικησ",
                "επενδυσ",
            ).map { "$NOT_AFTER_PRONOUN$it(τε|ε)" } +
                listOf(
                    "πληρωμη (εδω|τωρα|μεσω)",
                    "καταβαλ(ετε|ε)",
                    "κλικ",
                    "συνδεθ(ειτε|εισ)",
                    "πειτε",
                    "δωσ(τε|ε) (μου|μασ)",
                    "στειλ(τε|ε)[^.]{0,30}(κωδικ|iban|στοιχει|χρηματ|λεφτα|€)",
                    "κανετε αιτηση",
                    "ανοιξ(τε|ε) το συνημμενο",
                    "μεταφορα",
                    "iban",
                    "στοιχεια (τησ )?καρτασ",
                    "αριθμο (τησ )?καρτασ",
                ),
        )
    private val greekEveryday =
        anyOf(
            listOf("στειλ", "καλεσ", "τηλεφωνησ", "ψηφισ", "απαντησ", "επικοινωνησ").map {
                "$NOT_AFTER_PRONOUN$it(τε|ε)"
            } +
                listOf("γραψ(τε|ε) μου"),
        )
    private val greeklishSensitive =
        anyOf(
            listOf(
                "pliroste",
                "plirwste",
                "patiste",
                "kante klik",
                "epivevaiwste",
                "epibebaiwste",
                "kaneis mia metafora",
                "metafora",
            ),
            words = true,
        )
    private val greeklishEveryday = anyOf(listOf("steile", "steilte"), words = true)
    private val englishSensitive =
        anyOf(
            listOf(
                "pay",
                "click",
                "tap",
                "log ?in",
                "sign ?in",
                "verify",
                "confirm",
                "claim",
                "download",
                "install",
                "transfer",
                "deposit",
                "invest",
                "iban",
                "bank details",
                "update (your |the )?(details|card|payment|info|account)",
                "send (me|us) (the |your )?(money|code|details)",
                "share (the |your )?code",
                "card (details|number)",
            ),
            words = true,
        )
    private val englishEveryday =
        anyOf(listOf("call", "ring", "reply", "vote", "send (me|us|your)", "contact (our|us)"), words = true)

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

    /** Unsubscribe lines of marketing messages. Not "η διαγραφή του λογαριασμού σας" (account deletion). */
    private val optOut =
        anyOf(
            listOf(
                "απεγγραφ",
                "για (τη |την )?διαγραφη\\s*(:|απο (τη |την )?λιστα|εδω)",
                "unsubscrib",
                "opt[ -]?out",
                "(στειλ\\w*|reply|text|send) stop\\b",
                "\\bstop (στο|sto|to) \\d{4,5}\\b",
            ),
        )

    fun saysOptOut(normalized: String): Boolean = optOut.containsMatchIn(normalized)

    /** Every prize draw's words ("διεκδίκησε", "κάνε κλικ", "claim", "click", "tap"). */
    private val promoVerbs = Regex("διεκδικησ(τε|ε)|κλικ|kante klik|\\b(claim|click|tap)\\b")

    /** A sensitive request beyond a prize draw's "claim" / "click": pay, log in, code, card, account, install… */
    fun asksSensitiveBeyondPromo(normalized: String): Boolean = asksSensitive(promoVerbs.replace(normalized, " "))

    /** Any request, sensitive or everyday. */
    fun asksAction(normalized: String): Boolean =
        asksSensitive(normalized) ||
            listOf(greekEveryday, greeklishEveryday, englishEveryday).any { it.containsMatchIn(normalized) }

    /** Pay, tap / log in / verify, give a code, card or IBAN, install, transfer, invest. */
    fun asksSensitive(normalized: String): Boolean =
        listOf(greekSensitive, greeklishSensitive, englishSensitive).any { it.containsMatchIn(normalized) }

    fun saysNeverShare(normalized: String): Boolean = neverShare.containsMatchIn(normalized)

    // Greeklish (user report 2026-12-19): the same Greek words, folded like the text ([Greeklish.skeleton]).
    private fun folded(regex: Regex) = Regex(Greeklish.pattern(regex.pattern))

    private val foldedSensitive by lazy { folded(greekSensitive) }
    private val foldedEveryday by lazy { folded(greekEveryday) }
    private val foldedNeverShare by lazy { folded(neverShare) }
    private val foldedOptOut by lazy { folded(optOut) }
    private val foldedPromoVerbs by lazy { folded(promoVerbs) }

    fun asksSensitiveGreeklish(skeleton: String): Boolean = foldedSensitive.containsMatchIn(skeleton)

    fun asksActionGreeklish(skeleton: String): Boolean =
        asksSensitiveGreeklish(skeleton) || foldedEveryday.containsMatchIn(skeleton)

    fun saysNeverShareGreeklish(skeleton: String): Boolean = foldedNeverShare.containsMatchIn(skeleton)

    fun saysOptOutGreeklish(skeleton: String): Boolean =
        foldedOptOut.containsMatchIn(skeleton) && !asksSensitiveGreeklish(foldedPromoVerbs.replace(skeleton, " "))

    private fun anyOf(
        parts: List<String>,
        words: Boolean = false,
    ): Regex = Regex(parts.joinToString("|", if (words) "\\b(" else "(", if (words) ")\\b" else ")"))
}
