package eu.lelaps.feature.calls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.db.EventDao
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.db.ReportedNumber
import eu.lelaps.core.data.db.ReportedNumberDao
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.ui.components.icon
import eu.lelaps.core.ui.theme.LelapsTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

const val CALLS_ROUTE = "calls"

@HiltViewModel
class CallsViewModel
    @Inject
    constructor(
        events: EventDao,
        private val reported: ReportedNumberDao,
        private val rules: RulesProvider,
        private val clock: Clock,
    ) : ViewModel() {
        val recent: StateFlow<List<ProtectionEvent>> =
            events
                .recent(RECENT)
                .map { list -> list.filter { it.kind == EventKind.CALL }.distinctBy { it.subject }.take(SHOW) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val reportedNumbers: StateFlow<List<ReportedNumber>> =
            reported.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        fun report(e164: String) = viewModelScope.launch { reported.upsert(ReportedNumber(e164, clock.nowMillis())) }

        fun unreport(e164: String) = viewModelScope.launch { reported.delete(e164) }

        /** Returns false if the text is not a phone number. */
        fun reportTyped(text: String): Boolean {
            val country = rules.rules.value?.country ?: "GR"
            val n = NumberRules.normalize(text, country) ?: return false
            report(n.e164)
            return true
        }

        private companion object {
            const val RECENT = 300
            const val SHOW = 30
        }
    }

/** F5/F6: recent unknown callers, report a number, my reported numbers. */
@Composable
fun CallsScreen(viewModel: CallsViewModel = hiltViewModel()) {
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val reported by viewModel.reportedNumbers.collectAsStateWithLifecycle()
    val reportedSet = reported.map { it.number }.toSet()
    var typed by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.calls_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.calls_body), style = MaterialTheme.typography.bodyMedium)
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = {
                        typed = it
                        bad = false
                    },
                    label = { Text(stringResource(R.string.calls_report_hint)) },
                    isError = bad,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { if (viewModel.reportTyped(typed)) typed = "" else bad = true }) {
                    Text(stringResource(R.string.call_report_action))
                }
            }
        }
        item { Text(stringResource(R.string.calls_recent), style = MaterialTheme.typography.titleMedium) }
        if (recent.isEmpty()) item { Text(stringResource(R.string.calls_recent_empty)) }
        items(recent, key = { "r" + it.id }) { e ->
            val level = if (e.subject in reportedSet) RiskLevel.DANGER else e.level
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(level.icon(), contentDescription = null, tint = LelapsTheme.risk.main(level))
                Spacer(Modifier.width(8.dp))
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(NumberRules.display(e.subject), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.timeMillis)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (e.subject !in reportedSet) {
                    OutlinedButton(onClick = {
                        viewModel.report(e.subject)
                    }) { Text(stringResource(R.string.call_report_action)) }
                }
            }
        }
        item { Text(stringResource(R.string.calls_reported), style = MaterialTheme.typography.titleMedium) }
        items(reported, key = { "p" + it.number }) { r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(NumberRules.display(r.number), Modifier.weight(1f))
                IconButton(onClick = { viewModel.unreport(r.number) }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.calls_unreport))
                }
            }
        }
    }
}
