package eu.lelaps.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneDisabled
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import eu.lelaps.app.R
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.EntryCard
import eu.lelaps.feature.breach.BREACH_ROUTE
import eu.lelaps.feature.breach.BreachScreen
import eu.lelaps.feature.calls.CALLS_ROUTE
import eu.lelaps.feature.calls.CallsScreen
import eu.lelaps.feature.device.DEVICE_ROUTE
import eu.lelaps.feature.device.DeviceScreen
import eu.lelaps.feature.dns.ui.AdvancedDnsScreen
import eu.lelaps.feature.dns.ui.AppControlScreen
import eu.lelaps.feature.dns.ui.DnsRoutes
import eu.lelaps.feature.dns.ui.PrivacyReportScreen
import eu.lelaps.feature.help.HelpRoutes
import eu.lelaps.feature.help.NewsScreen
import eu.lelaps.feature.help.ScammedScreen
import eu.lelaps.feature.messages.CheckScreen
import eu.lelaps.feature.messages.MessageRoutes
import eu.lelaps.feature.messages.QrScanScreen
import eu.lelaps.feature.messages.SuspiciousMessagesScreen
import eu.lelaps.feature.messages.trial.TrialRules
import eu.lelaps.feature.messages.trial.TrialScreen
import eu.lelaps.feature.privacy.AccessGroup
import eu.lelaps.feature.privacy.AccessScreen
import eu.lelaps.feature.privacy.AdIdGuideScreen
import eu.lelaps.feature.privacy.GdprScreen
import eu.lelaps.feature.privacy.NoCallScreen
import eu.lelaps.feature.privacy.PrivacyRoutes
import eu.lelaps.feature.privacy.TrackerScanScreen
import eu.lelaps.feature.privacy.UnusedPermissionsScreen
import eu.lelaps.feature.breach.R as BreachR
import eu.lelaps.feature.calls.R as CallsR
import eu.lelaps.feature.device.R as DeviceR
import eu.lelaps.feature.dns.R as DnsR
import eu.lelaps.feature.help.R as HelpR
import eu.lelaps.feature.messages.R as MessagesR
import eu.lelaps.feature.privacy.R as PrivacyR

/** Wires feature screens into the app. */
object FeatureRoutes {
    val screens: ScreenRegistry =
        mapOf<String, @Composable (NavHostController) -> Unit>(
            DnsRoutes.APPS to { _ -> AppControlScreen() },
            DnsRoutes.REPORT to { _ -> PrivacyReportScreen() },
            DnsRoutes.ADVANCED to { _ -> AdvancedDnsScreen() },
            CALLS_ROUTE to { _ -> CallsScreen() },
            DEVICE_ROUTE to { _ -> DeviceScreen() },
            MessageRoutes.QR to { _ -> QrScanScreen() },
            MessageRoutes.SUSPICIOUS to { _ -> SuspiciousMessagesScreen() },
            MessageRoutes.TRIAL to { _ -> TrialScreen() },
            BREACH_ROUTE to { _ -> BreachScreen() },
            PrivacyRoutes.TRACKERS to { _ -> TrackerScanScreen() },
            PrivacyRoutes.UNUSED to { _ -> UnusedPermissionsScreen() },
            PrivacyRoutes.AD_ID to { _ -> AdIdGuideScreen() },
            PrivacyRoutes.GDPR to { _ -> GdprScreen() },
            PrivacyRoutes.NO_CALL to { _ -> NoCallScreen() },
            PrivacyRoutes.ACCESS to { _ -> AccessScreen() },
            HelpRoutes.SCAMMED to { nav -> ScammedScreen(onPasswords = { nav.navigate(BREACH_ROUTE) }) },
            HelpRoutes.SPYWARE to { nav ->
                eu.lelaps.feature.help.SpywareHelpScreen(onPhoneCheck = { nav.navigate(DEVICE_ROUTE) })
            },
            HelpRoutes.STALKERWARE to { nav ->
                eu.lelaps.feature.help.StalkerwareHelpScreen(onPhoneCheck = { nav.navigate(DEVICE_ROUTE) })
            },
            HelpRoutes.NEWS to { _ -> NewsScreen() },
            HelpRoutes.FEEDBACK to { nav -> eu.lelaps.feature.help.FeedbackScreen(onDone = { nav.popBackStack() }) },
            DATA_ROUTE to { _ -> DataScreen() },
        ) + accessScreens()

    /** "Who can see what": one route per group (Home rows open them). */
    private fun accessScreens(): ScreenRegistry =
        AccessGroup.entries.associate { group ->
            val screen: @Composable (NavHostController) -> Unit = { _ -> AccessScreen(group) }
            PrivacyRoutes.access(group) to screen
        }

    @Composable
    fun CheckTab(nav: NavHostController) {
        CheckScreen(
            onScanQr = { nav.navigate(MessageRoutes.QR) },
            onSuspicious = { nav.navigate(MessageRoutes.SUSPICIOUS) },
        )
    }

    @Composable
    fun PrivacyTab(nav: NavHostController) {
        TabPage(R.string.tab_privacy) {
            Entry(DeviceR.string.device_title, DeviceR.string.device_body, Icons.Filled.PhoneAndroid) {
                nav.navigate(DEVICE_ROUTE)
            }
            Entry(DnsR.string.report_title, DnsR.string.report_entry, Icons.Filled.BarChart) {
                nav.navigate(DnsRoutes.REPORT)
            }
            Entry(PrivacyR.string.access_section_title, PrivacyR.string.access_entry_body, Icons.Filled.Visibility) {
                nav.navigate(PrivacyRoutes.ACCESS)
            }
            Entry(PrivacyR.string.trackers_title, PrivacyR.string.trackers_body, Icons.Filled.Search) {
                nav.navigate(PrivacyRoutes.TRACKERS)
            }
            Entry(DnsR.string.apps_title, DnsR.string.apps_body, Icons.Filled.Apps) { nav.navigate(DnsRoutes.APPS) }
            Entry(DnsR.string.adv_title, DnsR.string.adv_body, Icons.Filled.Tune) { nav.navigate(DnsRoutes.ADVANCED) }
            Entry(PrivacyR.string.unused_title, PrivacyR.string.unused_body, Icons.Filled.Warning) {
                nav.navigate(PrivacyRoutes.UNUSED)
            }
            Entry(BreachR.string.breach_title, BreachR.string.breach_entry_body, Icons.Filled.Key) {
                nav.navigate(BREACH_ROUTE)
            }
            Entry(PrivacyR.string.adid_title, PrivacyR.string.adid_body, Icons.Filled.VisibilityOff) {
                nav.navigate(PrivacyRoutes.AD_ID)
            }
            Entry(PrivacyR.string.gdpr_title, PrivacyR.string.gdpr_body, Icons.Filled.Email) {
                nav.navigate(PrivacyRoutes.GDPR)
            }
            Entry(PrivacyR.string.nocall_title, PrivacyR.string.nocall_body, Icons.Filled.PhoneDisabled) {
                nav.navigate(PrivacyRoutes.NO_CALL)
            }
            AlertCard(
                RiskLevel.SAFE,
                stringResource(PrivacyR.string.photo_title),
                stringResource(PrivacyR.string.photo_entry_body),
            )
        }
    }

    /** Entries at the end of the Settings screen. */
    @Composable
    fun SettingsEntries(nav: NavHostController) {
        Entry(CallsR.string.calls_title, CallsR.string.calls_body, Icons.Filled.Call) { nav.navigate(CALLS_ROUTE) }
        Entry(DnsR.string.adv_title, DnsR.string.adv_body, Icons.Filled.Tune) { nav.navigate(DnsRoutes.ADVANCED) }
        Entry(R.string.data_title, R.string.data_entry, Icons.Filled.Lock) { nav.navigate(DATA_ROUTE) }
        val context = LocalContext.current
        Entry(HelpR.string.rate_title, HelpR.string.rate_body, Icons.Filled.Star) {
            eu.lelaps.feature.help.openPlayPage(context)
        }
        Entry(HelpR.string.feedback_title, HelpR.string.feedback_entry, Icons.Filled.Email) {
            nav.navigate(HelpRoutes.FEEDBACK)
        }
        // Phase 22.9: test versions only.
        if (TrialRules.isDebugBuild(LocalContext.current)) {
            Entry(MessagesR.string.trial_title, MessagesR.string.trial_entry, Icons.Filled.Science) {
                nav.navigate(MessageRoutes.TRIAL)
            }
        }
    }

    @Composable
    private fun Entry(
        title: Int,
        body: Int,
        icon: ImageVector,
        onClick: () -> Unit,
    ) = EntryCard(stringResource(title), stringResource(body), icon, onClick)
}

@Composable
fun TabPage(
    title: Int,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        content()
    }
}
