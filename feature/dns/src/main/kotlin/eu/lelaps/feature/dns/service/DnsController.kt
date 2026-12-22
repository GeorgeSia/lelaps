package eu.lelaps.feature.dns.service

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.provider.Settings
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.lists.ListSnapshot
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.DailyUpdateWorker
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.lists.ListVersion
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.core.ui.status.UiText
import eu.lelaps.feature.dns.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/** Starts/stops the VPN when the setting changes. Started once at app start. */
@Singleton
class DnsController
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val status: DnsStatusHolder,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        fun attach(app: Application) {
            scope.launch {
                val flags = settings.settings.map { it.webProtection to it.onboardingDone }.distinctUntilChanged()
                flags.collect { (on, ready) ->
                    when {
                        !ready -> Unit
                        !on -> LelapsVpnService.stop(app)
                        else -> apply(app, VpnChecks.autoStart(app, enabled = true))
                    }
                }
            }
        }

        fun ensureRunning() {
            scope.launch {
                val s = settings.current()
                // Also when already running: the service then only re-posts its notice (e.g. alerts were just
                // allowed). Safe, because autoStart never asks Android while another VPN app is active.
                apply(context, VpnChecks.autoStart(context, s.webProtection))
            }
        }

        private fun apply(
            context: Context,
            decision: AutoStart.Decision,
        ) {
            when (decision) {
                AutoStart.Decision.Start -> runCatchingStart(context)
                is AutoStart.Decision.Show -> status.set(decision.status)
                AutoStart.Decision.Nothing -> Unit
            }
        }

        private fun runCatchingStart(context: Context) {
            try {
                LelapsVpnService.start(context)
            } catch (e: IllegalStateException) {
                // Background start not allowed right now; the next app open or boot will try again.
                eu.lelaps.core.common.Log
                    .w("DnsController", "start postponed", e)
            }
        }
    }

/** Onboarding step: VPN consent (plan §6 notice). */
class VpnSetupStep(
    private val controller: DnsController,
) : SetupStep {
    override val id = "vpn"
    override val order = 10
    override val title = R.string.dns_step_title
    override val body = R.string.dns_step_body
    override val notice = R.string.dns_step_notice

    // Another VPN app active: the permission was given before (or will be asked on "Turn on again");
    // do not check, because checking would take the slot from that app (QA B21).
    override fun isDone(context: Context) = VpnChecks.otherVpnActive(context) || VpnChecks.hasConsent(context)

    override fun start(activity: Activity) {
        val intent = VpnService.prepare(activity)
        if (intent == null) {
            controller.ensureRunning()
        } else {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_VPN)
        }
    }

    companion object {
        const val REQUEST_VPN = 4202
    }
}

/** Home card: "Website protection". */
class WebProtectionComponent(
    private val holder: DnsStatusHolder,
    private val settings: SettingsRepository,
    private val lists: ListStore,
    private val clock: Clock,
) : ProtectionComponent {
    override val order = 10
    override val title = R.string.dns_component_title
    override val route = eu.lelaps.feature.dns.ui.DnsRoutes.ADVANCED

    override val status: Flow<ComponentStatus> =
        combine(holder.status, settings.settings, lists.snapshot) { s, prefs, snap ->
            val on = prefs.webProtection
            when {
                !on -> ComponentStatus(RiskLevel.CAUTION, R.string.dns_status_off)
                s == DnsStatus.RUNNING -> running(snap)
                s == DnsStatus.PAUSED && prefs.pausedNetwork != null ->
                    ComponentStatus(RiskLevel.CAUTION, R.string.dns_status_paused_network)
                s == DnsStatus.PAUSED -> ComponentStatus(RiskLevel.CAUTION, R.string.dns_status_paused)
                s == DnsStatus.NETWORK_BLOCKS ->
                    ComponentStatus(
                        RiskLevel.CAUTION,
                        R.string.dns_status_network_blocks,
                        { activity -> LelapsVpnService.pauseOnThisNetwork(activity) },
                        R.string.dns_fix_pause_network,
                    )
                s == DnsStatus.OTHER_VPN ->
                    ComponentStatus(
                        RiskLevel.CAUTION,
                        R.string.dns_status_other_vpn,
                        ::askConsent,
                        R.string.dns_fix_turn_on_again,
                    )
                s == DnsStatus.PRIVATE_DNS ->
                    ComponentStatus(
                        RiskLevel.CAUTION,
                        R.string.dns_status_private_dns,
                        ::openPrivateDnsSettings,
                        R.string.dns_fix_open,
                    )
                s == DnsStatus.NEEDS_PERMISSION ->
                    ComponentStatus(
                        RiskLevel.CAUTION,
                        R.string.dns_status_needs_permission,
                        ::askConsent,
                        R.string.dns_fix_turn_on,
                    )
                else ->
                    ComponentStatus(
                        RiskLevel.CAUTION,
                        R.string.dns_status_stopped,
                        ::askConsent,
                        R.string.dns_fix_turn_on,
                    )
            }
        }

    /** Security check L2: running on lists that stopped updating is said on Home, with "Update now". */
    private fun running(snap: ListSnapshot): ComponentStatus {
        val today = Instant.ofEpochMilli(clock.nowMillis()).atZone(ZoneOffset.UTC).toLocalDate()
        val days =
            ListVersion.staleDays(snap.updatedVersion, today)
                ?: return ComponentStatus(RiskLevel.SAFE, R.string.dns_status_running)
        val update = { activity: Activity -> DailyUpdateWorker.runNow(activity) }
        return ComponentStatus(
            RiskLevel.CAUTION,
            R.string.dns_status_lists_old,
            update,
            R.string.dns_fix_update_lists,
            findings =
                listOf(
                    Finding(
                        id = "web-lists-old",
                        level = RiskLevel.CAUTION,
                        title = UiText.Res(R.string.dns_lists_old, days.toString()),
                        action = FindingAction(R.string.dns_fix_update_lists) { update(it) },
                    ),
                ),
        )
    }

    private fun askConsent(activity: Activity) {
        val intent = VpnService.prepare(activity)
        if (intent == null) {
            LelapsVpnService.start(activity)
        } else {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, VpnSetupStep.REQUEST_VPN)
        }
    }

    private fun openPrivateDnsSettings(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }
}

/** Restarts protection after the phone starts or the app updates. */
@AndroidEntryPoint
class DnsBootReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: DnsController

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            controller.ensureRunning()
        }
    }
}
