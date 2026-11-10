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
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import eu.lelaps.app.R
import eu.lelaps.core.ui.components.EntryCard
import eu.lelaps.feature.calls.CALLS_ROUTE
import eu.lelaps.feature.calls.CallsScreen
import eu.lelaps.feature.device.DEVICE_ROUTE
import eu.lelaps.feature.device.DeviceScreen
import eu.lelaps.feature.dns.ui.AdvancedDnsScreen
import eu.lelaps.feature.dns.ui.AppControlScreen
import eu.lelaps.feature.dns.ui.DnsRoutes
import eu.lelaps.feature.dns.ui.PrivacyReportScreen
import eu.lelaps.feature.messages.CheckScreen
import eu.lelaps.feature.messages.MessageRoutes
import eu.lelaps.feature.messages.QrScanScreen
import eu.lelaps.feature.messages.SuspiciousMessagesScreen
import eu.lelaps.feature.calls.R as CallsR
import eu.lelaps.feature.device.R as DeviceR
import eu.lelaps.feature.dns.R as DnsR

/**
 * Wires feature screens into the app. Each phase adds its screens here.
 */
object FeatureRoutes {
    val screens: ScreenRegistry =
        mapOf(
            DnsRoutes.APPS to { _ -> AppControlScreen() },
            DnsRoutes.REPORT to { _ -> PrivacyReportScreen() },
            DnsRoutes.ADVANCED to { _ -> AdvancedDnsScreen() },
            CALLS_ROUTE to { _ -> CallsScreen() },
            DEVICE_ROUTE to { _ -> DeviceScreen() },
            MessageRoutes.QR to { _ -> QrScanScreen() },
            MessageRoutes.SUSPICIOUS to { _ -> SuspiciousMessagesScreen() },
        )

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
            EntryCard(
                stringResource(DeviceR.string.device_title),
                stringResource(DeviceR.string.device_body),
                Icons.Filled.PhoneAndroid,
                { nav.navigate(DEVICE_ROUTE) },
            )
            EntryCard(
                stringResource(DnsR.string.report_title),
                stringResource(DnsR.string.report_body),
                Icons.Filled.BarChart,
                { nav.navigate(DnsRoutes.REPORT) },
            )
            EntryCard(
                stringResource(DnsR.string.apps_title),
                stringResource(DnsR.string.apps_body),
                Icons.Filled.Apps,
                { nav.navigate(DnsRoutes.APPS) },
            )
        }
    }

    @Composable
    fun HelpTab(nav: NavHostController) {
        TabPage(R.string.tab_help) {}
    }

    /** Entries at the end of the Settings screen. */
    @Composable
    fun SettingsEntries(nav: NavHostController) {
        EntryCard(
            stringResource(CallsR.string.calls_title),
            stringResource(CallsR.string.calls_body),
            Icons.Filled.Call,
            { nav.navigate(CALLS_ROUTE) },
        )
        EntryCard(
            stringResource(DnsR.string.adv_title),
            stringResource(DnsR.string.adv_body),
            Icons.Filled.Tune,
            { nav.navigate(DnsRoutes.ADVANCED) },
        )
    }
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
