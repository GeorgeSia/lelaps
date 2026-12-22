package eu.lelaps.feature.dns.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.lelaps.core.data.apps.AppAccess
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.core.rules.CollectedData
import eu.lelaps.core.rules.TrackerKind
import eu.lelaps.core.ui.components.CardButton
import eu.lelaps.core.ui.components.FindingCard
import eu.lelaps.core.ui.components.ignoreObscuredTouches
import eu.lelaps.core.ui.status.openSafely
import eu.lelaps.feature.dns.R
import eu.lelaps.feature.dns.engine.DnsPresets
import eu.lelaps.feature.dns.engine.ServerCheck
import eu.lelaps.feature.dns.report.AppReport
import eu.lelaps.feature.dns.report.CompanyHits

object DnsRoutes {
    const val APPS = "dns/apps"
    const val REPORT = "dns/report"
    const val ADVANCED = "dns/advanced"
}

@Composable
private fun Title(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun AppIcon(app: AppInfo) {
    val bmp = remember(app.packageName) { app.icon?.toBitmap(96, 96)?.asImageBitmap() }
    if (bmp !=
        null
    ) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(40.dp))
    } else {
        Spacer(Modifier.size(40.dp))
    }
}

/** F2: per-app internet and tracker rules. */
@Composable
fun AppControlScreen(viewModel: AppControlViewModel = hiltViewModel()) {
    val apps by viewModel.appList.collectAsStateWithLifecycle()
    val s by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Title(R.string.apps_title)
            Text(stringResource(R.string.apps_body), style = MaterialTheme.typography.bodyMedium)
        }
        val list = apps
        if (list == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(list, key = { it.packageName }) { app ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(app)
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, style = MaterialTheme.typography.titleMedium)
                        }
                        SwitchRow(R.string.apps_internet, app.packageName !in s.appsWithoutInternet) {
                            viewModel.setInternet(app.packageName, it)
                        }
                        SwitchRow(
                            R.string.apps_trackers,
                            app.packageName !in s.appsTrackersAllowed,
                            enabled = s.blockTrackers,
                        ) {
                            viewModel.setTrackersBlocked(app.packageName, it)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    label: Int,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.ignoreObscuredTouches(),
            enabled = enabled,
        )
    }
}

/** F3: which app contacts which tracker company, what it collects, what the app can see (7 days). */
@Composable
fun PrivacyReportScreen(viewModel: PrivacyReportViewModel = hiltViewModel()) {
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Title(R.string.report_title)
            Text(stringResource(R.string.report_body), style = MaterialTheme.typography.bodyMedium)
        }
        val list = reports
        when {
            list == null -> item { CircularProgressIndicator() }
            list.isEmpty() ->
                item {
                    Text(stringResource(R.string.report_empty), style = MaterialTheme.typography.bodyLarge)
                }
            else -> {
                items(list, key = { it.packageName }) { r -> ReportCard(r) }
                item {
                    Text(stringResource(R.string.report_source_hint), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** One app: who it tried to reach, what they collect, what the app can see, one action. */
@Composable
private fun ReportCard(r: AppReport) {
    val context = LocalContext.current
    val reasons =
        buildList {
            if (r.adsWithPersonalData) {
                add(stringResource(R.string.report_caution_ads))
            }
            if (r.blockedThreats > 0) {
                add(pluralStringResource(R.plurals.report_threats, r.blockedThreats, r.blockedThreats))
            }
        }
    val subtitle =
        listOfNotNull(
            stringResource(R.string.report_android_part).takeIf { r.androidPart },
            pluralStringResource(R.plurals.report_trackers, r.trackerHits, r.trackerHits).takeIf { r.trackerHits > 0 },
        ).joinToString(" · ").ifEmpty { null }
    FindingCard(
        level = r.level,
        title = r.label,
        subtitle = subtitle,
        reasons = reasons,
        // Android's own parts have no permission screen worth opening (QA C11).
        primary =
            if (r.androidPart) {
                null
            } else {
                CardButton(stringResource(R.string.report_action_permissions)) {
                    val app = Uri.fromParts("package", r.packageName, null)
                    context.openSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
                }
            },
    ) {
        if (r.threatDomains.isNotEmpty()) {
            Text(
                pluralStringResource(
                    R.plurals.report_threat_domains,
                    r.threatDomains.size,
                    r.threatDomains.joinToString(", "),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (r.androidPart) {
            Text(stringResource(R.string.report_android_part_note), style = MaterialTheme.typography.bodyMedium)
        }
        r.companies.forEach { CompanyLine(it) }
        if (r.collects.isNotEmpty()) {
            Text(stringResource(R.string.report_collects_title), style = MaterialTheme.typography.labelLarge)
            Text(
                r.collects.map { stringResource(collectedLabel(it)) }.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (r.access.isNotEmpty()) {
            Text(stringResource(R.string.report_access_title), style = MaterialTheme.typography.labelLarge)
            Text(
                r.access.map { stringResource(accessLabel(it)) }.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun CompanyLine(hits: CompanyHits) {
    val c = hits.company
    val rest =
        if (c == null) {
            " · " + stringResource(R.string.report_times, hits.count)
        } else {
            " · " + stringResource(kindLabel(c.kind)) + " · " + stringResource(R.string.report_times, hits.count)
        }
    val linkColor = MaterialTheme.colorScheme.primary
    val text =
        buildAnnotatedString {
            if (c == null) {
                append(stringResource(R.string.report_other_trackers))
            } else {
                withLink(
                    LinkAnnotation.Url(
                        c.source,
                        TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(c.name) }
            }
            append(rest)
        }
    Column {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        if (hits.domains.isNotEmpty()) {
            Text(hits.domains.joinToString(", "), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun kindLabel(kind: TrackerKind): Int =
    when (kind) {
        TrackerKind.ANALYTICS -> R.string.report_kind_analytics
        TrackerKind.ADS -> R.string.report_kind_ads
        TrackerKind.ATTRIBUTION -> R.string.report_kind_attribution
        TrackerKind.CRASH -> R.string.report_kind_crash
        TrackerKind.SESSION_RECORDING -> R.string.report_kind_recording
        TrackerKind.MARKETING -> R.string.report_kind_marketing
    }

private fun collectedLabel(d: CollectedData): Int =
    when (d) {
        CollectedData.AD_ID -> R.string.report_data_ad_id
        CollectedData.DEVICE_ID -> R.string.report_data_device_id
        CollectedData.DEVICE_INFO -> R.string.report_data_device_info
        CollectedData.APP_USAGE -> R.string.report_data_app_usage
        CollectedData.APPROX_LOCATION -> R.string.report_data_approx_location
        CollectedData.PRECISE_LOCATION -> R.string.report_data_precise_location
        CollectedData.PURCHASES -> R.string.report_data_purchases
        CollectedData.CONTACT_INFO -> R.string.report_data_contact_info
        CollectedData.CRASH_LOGS -> R.string.report_data_crash_logs
        CollectedData.SCREEN_CONTENT -> R.string.report_data_screen
    }

private fun accessLabel(a: AppAccess): Int =
    when (a) {
        AppAccess.PRECISE_LOCATION -> R.string.report_access_precise_location
        AppAccess.APPROX_LOCATION -> R.string.report_access_approx_location
        AppAccess.BACKGROUND_LOCATION -> R.string.report_access_background_location
        AppAccess.CONTACTS -> R.string.report_access_contacts
        AppAccess.MICROPHONE -> R.string.report_access_microphone
        AppAccess.CAMERA -> R.string.report_access_camera
        AppAccess.SMS -> R.string.report_access_sms
        AppAccess.CALL_LOG -> R.string.report_access_call_log
        AppAccess.CALENDAR -> R.string.report_access_calendar
        AppAccess.PHOTOS_FILES -> R.string.report_access_photos
        AppAccess.NEARBY_DEVICES -> R.string.report_access_nearby
    }

/** 3.13–3.16: advanced settings (Pi-hole style). Not on the main screens. */
@Composable
fun AdvancedDnsScreen(viewModel: AdvancedDnsViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val test by viewModel.testResult.collectAsStateWithLifecycle()
    val serverSave by viewModel.serverSave.collectAsStateWithLifecycle()
    val updating by viewModel.isUpdating.collectAsStateWithLifecycle()
    val recent by viewModel.recentBlocked.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Title(R.string.adv_title)
            Text(stringResource(R.string.adv_body), style = MaterialTheme.typography.bodyMedium)
        }
        item {
            SwitchRow(R.string.adv_web_protection, s.webProtection) { viewModel.setWebProtection(it) }
            SwitchRow(R.string.adv_block_trackers, s.blockTrackers) { viewModel.setBlockTrackers(it) }
            Text(stringResource(R.string.adv_list_info, snap.threatsCount), style = MaterialTheme.typography.bodySmall)
            // Lists only get new versions once the update server is live; show their age honestly.
            eu.lelaps.core.lists.ListVersion.date(snap.threatsVersion)?.let { day ->
                Text(
                    stringResource(
                        R.string.adv_lists_date,
                        day.format(
                            java.time.format.DateTimeFormatter
                                .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM),
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item { HorizontalDivider() }
        item {
            DnsServerSection(
                current = s.dnsServer,
                test = test,
                save = serverSave,
                onSave = { viewModel.saveServer(it) },
                onTest = { viewModel.testServer(it) },
                onEdit = viewModel::clearSave,
            )
        }
        item { HorizontalDivider() }
        item {
            Text(stringResource(R.string.adv_lists_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.adv_lists_body), style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.adv_lists_quick),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DnsPresets.lists.forEach { l ->
                    val added = s.customLists.any { it.url == l.url }
                    FilterChip(
                        selected = added,
                        onClick = { if (added) viewModel.removeList(l.url) else viewModel.addList(l.url) },
                        label = { Text(stringResource(listLabel(l.id))) },
                    )
                }
            }
            AddField(R.string.adv_lists_hint, R.string.adv_lists_bad, KeyboardType.Uri) { viewModel.addList(it) }
            if (updating) CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(R.string.adv_lists_count, snap.customCount), style = MaterialTheme.typography.bodySmall)
        }
        items(s.customLists, key = { "list:" + it.url }) { list ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(list.url, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = list.enabled,
                    onCheckedChange = { viewModel.toggleList(list.url, it) },
                    modifier = Modifier.ignoreObscuredTouches(),
                )
                IconButton(onClick = { viewModel.removeList(list.url) }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.adv_remove))
                }
            }
        }
        item { HorizontalDivider() }
        item {
            Text(stringResource(R.string.adv_own_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.adv_own_body), style = MaterialTheme.typography.bodySmall)
            var block by remember { mutableStateOf(true) }
            // QA B9: the whole row (label too) selects the option.
            RadioRow(R.string.adv_own_block, block) { block = true }
            RadioRow(R.string.adv_own_allow, !block) { block = false }
            AddField(R.string.adv_own_hint, R.string.adv_own_bad, KeyboardType.Uri) { viewModel.addOwn(it, block) }
        }
        items(
            (
                s.ownBlockedDomains.map {
                    it to true
                } + s.ownAllowedDomains.map { it to false }
            ).sortedBy { it.first },
            // Keys carry their section: the same address can be in "My domains" and in "Blocked today".
            key = { (d, blocked) -> (if (blocked) "own-block:" else "own-allow:") + d },
        ) { (d, blocked) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (blocked) "⛔ " else "✓ ") + d, Modifier.weight(1f))
                IconButton(onClick = {
                    viewModel.removeOwn(d)
                }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.adv_remove)) }
            }
        }
        item { HorizontalDivider() }
        item { Text(stringResource(R.string.adv_recent_title), style = MaterialTheme.typography.titleMedium) }
        items(recent, key = { "recent:" + it.domain }) { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val label =
                    if (r.spyware) {
                        "🔴 ${r.domain} (${r.count}) · " +
                            stringResource(
                                R.string.adv_recent_spyware,
                            )
                    } else {
                        "${r.domain} (${r.count})"
                    }
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    viewModel.addOwn(r.domain, block = false)
                }) { Text(stringResource(R.string.adv_own_allow)) }
            }
        }
    }
}

@Composable
private fun DnsServerSection(
    current: DnsServer,
    test: TestResult?,
    save: ServerSave?,
    onSave: (DnsServer) -> Unit,
    onTest: (DnsServer) -> Unit,
    onEdit: () -> Unit,
) {
    // Phase 25: a plain server saved by an old version is not used; show Quad9 instead.
    val shown = if (ServerCheck.problem(current) == null) current else DnsServer.QUAD9
    var kind by remember(shown) { mutableStateOf(if (shown == DnsServer.QUAD9) null else shown.kind) }
    var address by remember(shown) { mutableStateOf(if (shown == DnsServer.QUAD9) "" else shown.address) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.adv_dns_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.adv_dns_quick), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DnsPresets.servers.forEach { p ->
                val selected =
                    if (p.server ==
                        DnsServer.QUAD9
                    ) {
                        kind == null
                    } else {
                        kind == p.server.kind && address == p.server.address
                    }
                FilterChip(
                    selected = selected,
                    onClick = {
                        kind = if (p.server == DnsServer.QUAD9) null else p.server.kind
                        address = if (p.server == DnsServer.QUAD9) "" else p.server.address
                        onEdit()
                    },
                    label = { Text(p.name) },
                )
            }
        }
        listOf(
            null to R.string.adv_dns_quad9,
            DnsServer.Kind.DOH to R.string.adv_dns_doh,
            DnsServer.Kind.DOT to R.string.adv_dns_dot,
        ).forEach { (k, label) ->
            RadioRow(label, kind == k) {
                kind = k
                onEdit()
            }
        }
        val problem =
            when (save) {
                ServerSave.NOT_ENCRYPTED -> R.string.adv_dns_not_encrypted
                ServerSave.INVALID -> R.string.adv_dns_invalid
                ServerSave.NO_ANSWER -> R.string.adv_dns_no_answer
                else -> null
            }
        if (kind != null) {
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it.trim()
                    onEdit()
                },
                isError = problem != null,
                supportingText = problem?.let { id -> { Text(stringResource(id)) } },
                label = { Text(stringResource(R.string.adv_dns_address)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val candidate = kind?.let { DnsServer(it, address) } ?: DnsServer.QUAD9
        val ready = (kind == null || address.isNotBlank()) && save != ServerSave.CHECKING
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                onTest(candidate)
            }, enabled = ready) { Text(stringResource(R.string.adv_dns_test)) }
            Button(onClick = { onSave(candidate) }, enabled = ready) { Text(stringResource(R.string.adv_save)) }
            when {
                save == ServerSave.CHECKING || test == TestResult.Running ->
                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                    )
                save == ServerSave.SAVED ->
                    Text("✓ " + stringResource(R.string.adv_dns_saved), color = MaterialTheme.colorScheme.primary)
                test == TestResult.Ok ->
                    Text("✓ " + stringResource(R.string.adv_dns_ok), color = MaterialTheme.colorScheme.primary)
                test == TestResult.Failed ->
                    Text("✗ " + stringResource(R.string.adv_dns_fail), color = MaterialTheme.colorScheme.error)
                else -> Unit
            }
        }
        Text(stringResource(R.string.adv_dns_fallback), style = MaterialTheme.typography.bodySmall)
    }
}

private fun listLabel(id: String): Int =
    when (id) {
        "fake" -> R.string.adv_list_fake
        else -> R.string.adv_list_gambling
    }

@Composable
private fun AddField(
    hint: Int,
    error: Int,
    keyboard: KeyboardType,
    onAdd: (String) -> Boolean,
) {
    var text by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                bad = false
            },
            label = { Text(stringResource(hint)) },
            isError = bad,
            supportingText = if (bad) ({ Text(stringResource(error)) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            if (onAdd(text)) text = "" else bad = true
        }) { Text(stringResource(R.string.adv_add)) }
    }
}

@Composable
private fun RadioRow(
    label: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .ignoreObscuredTouches()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(label), Modifier.padding(start = 8.dp))
    }
}
