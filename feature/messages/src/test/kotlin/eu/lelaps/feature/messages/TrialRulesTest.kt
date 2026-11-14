package eu.lelaps.feature.messages

import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.feature.messages.trial.TrialData
import eu.lelaps.feature.messages.trial.TrialRules
import org.junit.Assert.assertEquals
import org.junit.Test

class TrialRulesTest {
    @Test
    fun `channel comes from the kind of app, not the app itself`() {
        assertEquals("sms", TrialRules.channelOf("com.google.android.apps.messaging"))
        assertEquals("sms", TrialRules.channelOf("com.samsung.android.messaging"))
        assertEquals("email", TrialRules.channelOf("com.google.android.gm"))
        assertEquals("email", TrialRules.channelOf("com.samsung.android.email.provider"))
        assertEquals("email", TrialRules.channelOf("com.microsoft.office.outlook"))
        assertEquals("chat", TrialRules.channelOf("com.viber.voip"))
    }

    @Test
    fun `every check is counted, only alerts are listed, without text or sender`() {
        var d = TrialData()
        d =
            TrialRules.add(
                d,
                day = 20261114,
                time = "10:05",
                channel = "sms",
                level = RiskLevel.SAFE,
                reasons = emptyList(),
            )
        d = TrialRules.add(d, 20261114, "10:07", "sms", RiskLevel.CAUTION, listOf(ReasonCode.TEXT_MODEL))
        d = TrialRules.add(d, 20261115, "09:00", "email", RiskLevel.SAFE, emptyList())
        assertEquals(mapOf("sms" to 2, "email" to 1), TrialRules.checkedPerChannel(d))
        assertEquals(1, d.alerts.size)
        assertEquals(listOf(ReasonCode.TEXT_MODEL), d.alerts.single().reasons)
    }

    @Test
    fun `the alert list keeps the newest entries only`() {
        var d = TrialData()
        repeat(TrialRules.MAX_ALERTS + 5) {
            d =
                TrialRules.add(d, 20261114, "10:00", "chat", RiskLevel.DANGER, emptyList())
        }
        assertEquals(TrialRules.MAX_ALERTS, d.alerts.size)
        assertEquals(TrialRules.MAX_ALERTS + 5, TrialRules.checkedPerChannel(d).getValue("chat"))
    }
}
