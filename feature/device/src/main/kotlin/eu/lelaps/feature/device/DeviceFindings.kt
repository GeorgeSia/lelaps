package eu.lelaps.feature.device

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.ui.DeepLink
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.UiText
import eu.lelaps.core.ui.status.openSafely
import eu.lelaps.core.ui.text.textRes

/** Turns audited apps into precise home-screen findings: which app, why, what to do. */
object AppFindings {
    fun from(
        apps: List<AuditedApp>,
        trust: suspend (AuditedApp) -> Unit,
    ): List<Finding> =
        apps
            .filter { it.verdict.level != RiskLevel.SAFE }
            .sortedWith(compareByDescending<AuditedApp> { it.verdict.level.ordinal }.thenBy { it.label })
            .map { app -> finding(app, trust) }

    private fun finding(
        app: AuditedApp,
        trust: suspend (AuditedApp) -> Unit,
    ): Finding {
        val danger = app.verdict.level == RiskLevel.DANGER
        val openSettings =
            FindingAction(R.string.device_app_settings) { activity ->
                activity.openSafely(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")),
                )
            }
        val remove =
            FindingAction(R.string.app_alert_remove) { activity ->
                activity.openSafely(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
            }
        val trustAction = if (app.canTrust()) FindingAction(R.string.app_trust) { trust(app) } else null
        val help =
            app.helpRoute()?.let { route ->
                FindingAction(R.string.spy_what_to_do) { activity ->
                    DeepLink.intent(activity, route)?.let(activity::openSafely)
                }
            }
        val helpFirst = app.verdict.action == UserAction.GET_HELP && help != null
        return Finding(
            id = "app:${app.packageName}",
            level = app.verdict.level,
            title = UiText.Plain(app.label),
            reasons = app.verdict.reasons.map { UiText.Res(it.textRes()) },
            action =
                when {
                    helpFirst -> help!!
                    danger -> remove
                    else -> openSettings
                },
            more =
                listOfNotNull(
                    if (danger || helpFirst) openSettings else null,
                    help.takeIf { !helpFirst },
                    trustAction,
                ),
        )
    }
}

/** Turns phone health checks into findings (e.g. "Screen lock: off" with "Fix"). */
object HealthFindings {
    fun from(items: List<HealthItem>): List<Finding> =
        items
            .filter { it.level != RiskLevel.SAFE }
            .sortedByDescending { it.level.ordinal }
            .map { h ->
                Finding(
                    id = "health:${h.id}",
                    level = h.level,
                    title = UiText.Res(h.title),
                    reasons = listOf(UiText.Res(h.text, h.textArg)),
                    action = h.fix?.let { intent -> FindingAction(R.string.device_fix) { it.openSafely(intent) } },
                )
            }
}
