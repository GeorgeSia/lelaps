package eu.lelaps.feature.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.CardButton
import eu.lelaps.core.ui.components.FindingCard
import eu.lelaps.core.ui.text.textRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

const val DEVICE_ROUTE = "device"

data class DeviceState(
    val health: List<HealthItem> = emptyList(),
    val apps: List<AuditedApp>? = null,
    /** Apps the user marked as trusted (can be undone). */
    val trusted: List<AuditedApp> = emptyList(),
)

@HiltViewModel
class DeviceViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val checker: AppChecker,
    ) : ViewModel() {
        private val state = MutableStateFlow(DeviceState())
        val ui: StateFlow<DeviceState> = state.asStateFlow()

        fun refresh() =
            viewModelScope.launch {
                val health = withContext(Dispatchers.Default) { HealthChecker(context).run() }
                state.value = state.value.copy(health = health)
                val all = checker.audit()
                state.value =
                    state.value.copy(
                        apps =
                            all.filter {
                                it.verdict.level != RiskLevel.SAFE
                            }.sortedByDescending { it.verdict.level.ordinal },
                        trusted = all.filter { it.userTrusted }.sortedBy { it.label },
                    )
            }

        fun trust(app: AuditedApp) =
            viewModelScope.launch {
                checker.trust(app.packageName, app.signer)
                refresh()
            }

        fun untrust(app: AuditedApp) =
            viewModelScope.launch {
                checker.untrust(app.packageName)
                refresh()
            }
    }

private fun Context.open(intent: Intent?) {
    if (intent == null) return
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** plan F14, F15, F17: phone check and app check with one-tap fixes. */
@Composable
fun DeviceScreen(viewModel: DeviceViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(stringResource(R.string.device_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.device_body), style = MaterialTheme.typography.bodyMedium)
        }
        items(ui.health, key = { it.id }) { h ->
            AlertCard(
                level = h.level,
                title = stringResource(h.title),
                body = if (h.textArg != null) stringResource(h.text, h.textArg) else stringResource(h.text),
                actionLabel =
                    if (h.tipAction != null) {
                        stringResource(h.tipAction)
                    } else if (h.fix != null &&
                        h.level != RiskLevel.SAFE ||
                        h.id == "play_protect"
                    ) {
                        stringResource(R.string.device_fix)
                    } else {
                        null
                    },
                onAction = { context.open(h.fix) },
            )
        }
        item { Text(stringResource(R.string.apps_component_title), style = MaterialTheme.typography.titleLarge) }
        val apps = ui.apps
        when {
            apps == null -> item { CircularProgressIndicator() }
            apps.isEmpty() -> item { AlertCard(RiskLevel.SAFE, stringResource(R.string.apps_status_ok), null) }
            else ->
                items(apps, key = { it.packageName }) { app ->
                    val danger = app.verdict.level == RiskLevel.DANGER
                    val help = app.helpRoute()?.let { eu.lelaps.core.ui.DeepLink.intent(context, it) }
                    val helpFirst = help != null && app.verdict.action == eu.lelaps.core.common.UserAction.GET_HELP
                    val settingsIntent =
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                    FindingCard(
                        level = app.verdict.level,
                        title = app.label,
                        reasons = app.verdict.reasons.map { res.getString(it.textRes()) },
                        primary =
                            if (helpFirst) {
                                CardButton(stringResource(R.string.spy_what_to_do)) { context.open(help) }
                            } else if (danger) {
                                CardButton(stringResource(R.string.app_alert_remove)) {
                                    context.open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
                                }
                            } else {
                                CardButton(stringResource(R.string.device_app_settings)) {
                                    context.open(settingsIntent)
                                }
                            },
                        secondary =
                            listOfNotNull(
                                if (danger || helpFirst) {
                                    CardButton(stringResource(R.string.device_app_settings)) {
                                        context.open(settingsIntent)
                                    }
                                } else {
                                    null
                                },
                                if (help != null && !helpFirst) {
                                    CardButton(stringResource(R.string.spy_what_to_do)) { context.open(help) }
                                } else {
                                    null
                                },
                                if (app.canTrust()) {
                                    CardButton(stringResource(R.string.app_trust)) { viewModel.trust(app) }
                                } else {
                                    null
                                },
                            ),
                    )
                }
        }
        if (ui.trusted.isNotEmpty()) {
            item {
                Text(stringResource(R.string.app_trusted_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.app_trusted_body), style = MaterialTheme.typography.bodySmall)
            }
            items(ui.trusted, key = { "t-" + it.packageName }) { app ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { viewModel.untrust(app) }) { Text(stringResource(R.string.app_untrust)) }
                }
            }
        }
        item { Row {} }
        item { OutlinedButton(onClick = { viewModel.refresh() }) { Text(stringResource(R.string.device_recheck)) } }
    }
}
