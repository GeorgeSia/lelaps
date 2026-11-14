package eu.lelaps.feature.messages.trial

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.components.icon
import eu.lelaps.core.ui.text.textRes
import eu.lelaps.core.ui.theme.LelapsTheme
import eu.lelaps.feature.messages.R
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrialViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val log: TrialLog,
    ) : ViewModel() {
        val on: StateFlow<AppSettings> =
            settings.settings.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                AppSettings(),
            )
        val data: StateFlow<TrialData?> = log.data

        init {
            viewModelScope.launch { log.load() }
        }

        fun setOn(value: Boolean) = viewModelScope.launch { settings.update { it.copy(trialMode = value) } }

        fun clear() = viewModelScope.launch { log.clear() }
    }

/** Debug builds only (22.9): trial results, counts only. */
@Composable
fun TrialScreen(viewModel: TrialViewModel = hiltViewModel()) {
    val settings by viewModel.on.collectAsStateWithLifecycle()
    val data by viewModel.data.collectAsStateWithLifecycle()
    val d = data ?: TrialData()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.trial_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.trial_body), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.trial_switch), Modifier.weight(1f))
                Switch(checked = settings.trialMode, onCheckedChange = { viewModel.setOn(it) })
            }
        }
        item {
            val checked = TrialRules.checkedPerChannel(d)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("sms", "chat", "email").forEach { ch ->
                    val alerts = d.alerts.filter { it.channel == ch }
                    Text(
                        stringResource(
                            R.string.trial_line,
                            ch.uppercase(),
                            checked[ch] ?: 0,
                            alerts.count { it.level == RiskLevel.CAUTION },
                            alerts.count { it.level == RiskLevel.DANGER },
                        ),
                    )
                }
                OutlinedButton(onClick = { viewModel.clear() }) { Text(stringResource(R.string.trial_clear)) }
            }
        }
        items(d.alerts.asReversed()) { a ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(a.level.icon(), contentDescription = null, tint = LelapsTheme.risk.main(a.level))
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("${a.day % 100}/${a.day / 100 % 100} ${a.time} · ${a.channel.uppercase()}")
                        a.reasons.forEach {
                            Text("• " + stringResource(it.textRes()), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
