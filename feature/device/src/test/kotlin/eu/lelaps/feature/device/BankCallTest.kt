package eu.lelaps.feature.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankCallTest {
    @Test
    fun `a phone call on any SIM or a WhatsApp or Viber call counts as a call`() {
        assertTrue(CallRules.inCall(telephonyActive = true, audioMode = 0))
        assertTrue(CallRules.inCall(telephonyActive = false, audioMode = 2)) // MODE_IN_CALL
        assertTrue(CallRules.inCall(telephonyActive = false, audioMode = 3)) // MODE_IN_COMMUNICATION (VoIP)
    }

    @Test
    fun `music, ringing or nothing is not a call`() {
        assertFalse(CallRules.inCall(telephonyActive = false, audioMode = 0)) // MODE_NORMAL
        assertFalse(CallRules.inCall(telephonyActive = false, audioMode = 1)) // MODE_RINGTONE
    }

    @Test
    fun `no - closes and asks nothing more`() {
        assertEquals(
            BankOverlayFlow.Result(BankOverlayFlow.Step.CLOSED, goHome = false),
            BankOverlayFlow.next(BankOverlayFlow.Step.QUESTION, BankOverlayFlow.Answer.NO),
        )
    }

    @Test
    fun `yes - shows the scam warning`() {
        assertEquals(
            BankOverlayFlow.Result(BankOverlayFlow.Step.WARNING, goHome = false),
            BankOverlayFlow.next(BankOverlayFlow.Step.QUESTION, BankOverlayFlow.Answer.YES),
        )
    }

    @Test
    fun `warning - close bank app goes home, continue only closes the warning`() {
        assertEquals(
            BankOverlayFlow.Result(BankOverlayFlow.Step.CLOSED, goHome = true),
            BankOverlayFlow.next(BankOverlayFlow.Step.WARNING, BankOverlayFlow.Answer.CLOSE_BANK_APP),
        )
        assertEquals(
            BankOverlayFlow.Result(BankOverlayFlow.Step.CLOSED, goHome = false),
            BankOverlayFlow.next(BankOverlayFlow.Step.WARNING, BankOverlayFlow.Answer.CONTINUE),
        )
    }
}
