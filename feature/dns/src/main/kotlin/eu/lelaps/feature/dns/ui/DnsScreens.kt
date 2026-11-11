package eu.lelaps.feature.dns.ui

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.feature.dns.R
import eu.lelaps.feature.dns.engine.DnsPresets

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
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** F3: which app contacts which tracker, and how often (last 7 days). */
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
            else ->
                items(list, key = { it.packageName }) { r ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r.label, style = MaterialTheme.typography.titleMedium)
                            if (r.trackerHits > 0) Text(stringResource(R.string.report_trackers, r.trackerHits))
                            if (r.blockedThreats > 0) Text(stringResource(R.string.report_threats, r.blockedThreats))
                            r.topTrackers.forEach { (d, n) ->
                                Text("• $d ($n)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
        }
    }
}

/** 3.13–3.16: advanced settings (Pi-hole style). Not on the main screens. */
@Composable
fun AdvancedDnsScreen(viewModel: AdvancedDnsViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val test by viewModel.testResult.collectAsStateWithLifecycle()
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
        }
        item { HorizontalDivider() }
        item { DnsServerSection(s.dnsServer, test, viewModel::setServer, viewModel::testServer) }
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
        items(s.customLists, key = { it.url }) { list ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(list.url, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(checked = list.enabled, onCheckedChange = { viewModel.toggleList(list.url, it) })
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = block, onClick = { block = true })
                Text(stringResource(R.string.adv_own_block))
                Spacer(Modifier.width(12.dp))
                RadioButton(selected = !block, onClick = { block = false })
                Text(stringResource(R.string.adv_own_allow))
            }
            AddField(R.string.adv_own_hint, R.string.adv_own_bad, KeyboardType.Uri) { viewModel.addOwn(it, block) }
        }
        items(
            (
                s.ownBlockedDomains.map {
                    it to true
                } + s.ownAllowedDomains.map { it to false }
            ).sortedBy { it.first },
            key = { it.first },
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
        items(recent, key = { it.packageName + it.domain }) { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${r.domain} (${r.count})", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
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
    onSave: (DnsServer) -> Boolean,
    onTest: (DnsServer) -> Unit,
) {
    var kind by remember(current) { mutableStateOf(if (current == DnsServer.QUAD9) null else current.kind) }
    var address by remember(current) { mutableStateOf(if (current == DnsServer.QUAD9) "" else current.address) }
    var invalid by remember { mutableStateOf(false) }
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
                        invalid = false
                    },
                    label = { Text(p.name) },
                )
            }
            FilterChip(
                selected = kind == DnsServer.Kind.PLAIN,
                onClick = {
                    if (kind != DnsServer.Kind.PLAIN) address = ""
                    kind = DnsServer.Kind.PLAIN
                    invalid = false
                },
                label = { Text(stringResource(R.string.adv_dns_pihole)) },
            )
        }
        if (kind == DnsServer.Kind.PLAIN) {
            Text(stringResource(R.string.adv_dns_pihole_hint), style = MaterialTheme.typography.bodySmall)
        }
        listOf(
            null to R.string.adv_dns_quad9,
            DnsServer.Kind.DOH to R.string.adv_dns_doh,
            DnsServer.Kind.DOT to R.string.adv_dns_dot,
            DnsServer.Kind.PLAIN to R.string.adv_dns_plain,
        )
            .forEach { (k, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = kind == k, onClick = { kind = k })
                    Text(stringResource(label))
                }
            }
        if (kind != null) {
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it.trim()
                    invalid = false
                },
                isError = invalid,
                supportingText = if (invalid) ({ Text(stringResource(R.string.adv_dns_invalid)) }) else null,
                label = { Text(stringResource(R.string.adv_dns_address)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val candidate = kind?.let { DnsServer(it, address) } ?: DnsServer.QUAD9
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                onTest(candidate)
            }, enabled = kind == null || address.isNotBlank()) { Text(stringResource(R.string.adv_dns_test)) }
            Button(onClick = {
                onSave(candidate)
            }, enabled = kind == null || address.isNotBlank()) { Text(stringResource(R.string.adv_save)) }
            when (test) {
                TestResult.Running -> CircularProgressIndicator(Modifier.size(20.dp))
                TestResult.Ok ->
                    Text(
                        "✓ " + stringResource(R.string.adv_dns_ok),
                        color = MaterialTheme.colorScheme.primary,
                    )
                TestResult.Failed ->
                    Text(
                        "✗ " + stringResource(R.string.adv_dns_fail),
                        color = MaterialTheme.colorScheme.error,
                    )
                null -> Unit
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
