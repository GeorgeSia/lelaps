package eu.lelaps.feature.device

/** When is the user "in a call" for the bank warning (plan F13). */
object CallRules {
    // AudioManager.MODE_IN_CALL, MODE_IN_COMMUNICATION (VoIP: WhatsApp, Viber…), MODE_CALL_REDIRECT,
    // MODE_COMMUNICATION_REDIRECT. Not MODE_RINGTONE: a ringing phone is not a call yet.
    private val callModes = setOf(2, 3, 5, 6)

    /**
     * QA D12 (Fold 3): the phone-state signal alone missed a real call. The audio mode is set by Android
     * for every call, on any SIM and for app calls, and needs no permission.
     */
    fun inCall(
        telephonyActive: Boolean,
        audioMode: Int,
    ): Boolean = telephonyActive || audioMode in callModes
}

/** The overlay that asks when a bank app opens during a call (user design, QA D12). */
object BankOverlayFlow {
    enum class Step { QUESTION, WARNING, CLOSED }

    enum class Answer { YES, NO, CLOSE_BANK_APP, CONTINUE }

    data class Result(
        val step: Step,
        val goHome: Boolean,
    )

    fun next(
        step: Step,
        answer: Answer,
    ): Result =
        when {
            step == Step.QUESTION && answer == Answer.YES -> Result(Step.WARNING, goHome = false)
            answer == Answer.CLOSE_BANK_APP -> Result(Step.CLOSED, goHome = true)
            else -> Result(Step.CLOSED, goHome = false)
        }
}
