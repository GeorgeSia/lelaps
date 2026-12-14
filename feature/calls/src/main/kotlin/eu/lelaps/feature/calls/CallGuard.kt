package eu.lelaps.feature.calls

import android.app.Activity
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.CallScreeningService
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertAction
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.Redact
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.Reason
import eu.lelaps.core.data.community.SharedNumbers
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.db.ReportedNumber
import eu.lelaps.core.data.db.ReportedNumberDao
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.core.ui.status.pollingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import eu.lelaps.core.data.settings.CallResponse as UserChoice

/**
 * plan F5: checks incoming calls from numbers not in contacts (Android only sends those to us).
 * Needs the "call screening" role. No call log permission.
 */
@AndroidEntryPoint
class LelapsCallScreeningService : CallScreeningService() {
    @Inject lateinit var rules: RulesProvider

    @Inject lateinit var reported: ReportedNumberDao

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var notifier: AlertNotifier

    @Inject lateinit var events: EventDao

    @Inject lateinit var clock: Clock

    @Inject lateinit var shared: SharedNumbers

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallScreeningService.CallResponse.Builder().build())
            return
        }
        // Android waits only a few seconds for an answer: keep this fast, with a time limit.
        val decision =
            runBlocking {
                withTimeoutOrNull(DECIDE_TIMEOUT_MS) { decide(details.handle?.schemeSpecificPart) }
            }
        val response = CallScreeningService.CallResponse.Builder()
        if (decision != null) {
            when (decision.response) {
                UserChoice.BLOCK ->
                    response.setDisallowCall(true).setRejectCall(true).setSkipNotification(true)
                UserChoice.SILENCE_AND_NOTIFY -> response.setSilenceCall(true)
                UserChoice.NOTIFY -> Unit
            }
        }
        respondToCall(details, response.build())
        if (decision != null) scope.launch { report(decision) }
    }

    private data class Decision(
        val number: CallerNumber,
        val verdict: Verdict,
        val response: UserChoice,
        val shared: ListEntry?,
    )

    private suspend fun decide(raw: String?): Decision? {
        val r = rules.current()
        val number = NumberRules.normalize(raw, r.country) ?: return null
        val listed = shared.find(number.e164)
        val verdict =
            NumberRules.check(
                number,
                r.region,
                r.global,
                reported.find(number.e164)?.isScam == true,
                listed,
                ownCallingCode = r.callingCode,
            )
        // Remember every screened call (local only) so the user can report it later.
        events.insert(
            ProtectionEvent(
                timeMillis = clock.nowMillis(),
                kind = EventKind.CALL,
                level = verdict.level,
                reasons = verdict.reasons,
                action = verdict.action,
                subject = number.e164,
            ),
        )
        if (verdict.level == RiskLevel.SAFE) return null
        val response = CallChoice.pick(verdict, settings.current().responses)
        Log.i(TAG, "call ${Redact.phone(number.e164)}: ${verdict.level} -> $response")
        return Decision(number, verdict, response, listed)
    }

    private fun report(d: Decision) {
        val shown = NumberRules.display(d.number.e164)
        val unwanted = ReasonCode.CALL_SHARED_UNWANTED in d.verdict.reasons
        val (title, text) = if (unwanted) unwantedTexts(d, shown) else scamTexts(d, shown)
        notifier.show(
            Alert(
                key = "call",
                level = d.verdict.level,
                title = title,
                text = text,
                action =
                    AlertAction(
                        getString(R.string.call_report_action),
                        ReportNumberReceiver.intent(this, d.number.e164),
                    ),
            ),
        )
    }

    /** Shared list: advertising, a company or other unwanted calls (Phase 19a). */
    private fun unwantedTexts(
        d: Decision,
        shown: String,
    ): Pair<String, String> {
        val blocked = d.response == UserChoice.BLOCK
        val company = d.shared?.company
        val title =
            when {
                blocked -> getString(R.string.call_alert_unwanted_blocked, shown)
                d.shared?.reason == Reason.COMPANY && company != null ->
                    getString(R.string.call_alert_company, shown, company)
                d.shared?.reason == Reason.COMPANY -> getString(R.string.call_alert_company_unknown, shown)
                d.shared?.reason == Reason.SALES -> getString(R.string.call_alert_sales, shown)
                else -> getString(R.string.call_alert_unwanted, shown)
            }
        val text =
            getString(if (blocked) R.string.call_alert_unwanted_blocked_text else R.string.call_alert_unwanted_text)
        return title to text
    }

    private fun scamTexts(
        d: Decision,
        shown: String,
    ): Pair<String, String> {
        val title =
            getString(
                when {
                    d.verdict.level == RiskLevel.DANGER && d.response == UserChoice.BLOCK ->
                        R.string.call_alert_blocked
                    d.verdict.level == RiskLevel.DANGER -> R.string.call_alert_scam
                    else -> R.string.call_alert_suspicious
                },
                shown,
            )
        val text =
            getString(
                when {
                    // QA D7: the call was already rejected; "if you answered, hang up" makes no sense here.
                    d.verdict.level == RiskLevel.DANGER && d.response == UserChoice.BLOCK ->
                        R.string.call_alert_blocked_text
                    d.verdict.level == RiskLevel.DANGER -> R.string.call_alert_scam_text
                    else -> R.string.call_alert_wangiri_text
                },
            )
        return title to text
    }

    private companion object {
        const val TAG = "CallGuard"
        const val DECIDE_TIMEOUT_MS = 1500L
    }
}

/** Notification button "Report as scam" (plan F6). */
@AndroidEntryPoint
class ReportNumberReceiver : BroadcastReceiver() {
    @Inject lateinit var reported: ReportedNumberDao

    @Inject lateinit var notifier: AlertNotifier

    @Inject lateinit var clock: Clock

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                reported.upsert(ReportedNumber(number, clock.nowMillis()))
                notifier.cancel("call")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_NUMBER = "number"
        private const val ACTION = "eu.lelaps.calls.REPORT"

        fun intent(
            context: Context,
            e164: String,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                e164.hashCode(),
                Intent(context, ReportNumberReceiver::class.java).setAction(ACTION).putExtra(EXTRA_NUMBER, e164),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}

object CallRole {
    fun held(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

    fun request(activity: Activity) {
        val rm = activity.getSystemService(RoleManager::class.java) ?: return
        if (!rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return
        @Suppress("DEPRECATION")
        activity.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), REQUEST)
    }

    const val REQUEST = 4301
}

class CallSetupStep : SetupStep {
    override val id = "calls"
    override val order = 20
    override val title = R.string.call_step_title
    override val body = R.string.call_step_body
    override val notice = R.string.call_step_notice

    override fun isDone(context: Context) = CallRole.held(context)

    override fun start(activity: Activity) = CallRole.request(activity)
}

class CallComponent(
    private val context: Context,
) : ProtectionComponent {
    override val order = 20
    override val title = R.string.call_component_title
    override val route = CALLS_ROUTE

    override val status: Flow<ComponentStatus> =
        pollingStatus {
            if (CallRole.held(context)) {
                ComponentStatus(RiskLevel.SAFE, R.string.call_status_on)
            } else {
                ComponentStatus(RiskLevel.CAUTION, R.string.call_status_off, CallRole::request, R.string.call_fix)
            }
        }
}
