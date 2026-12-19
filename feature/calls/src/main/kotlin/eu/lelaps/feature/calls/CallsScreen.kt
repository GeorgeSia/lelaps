package eu.lelaps.feature.calls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.community.Reason
import eu.lelaps.core.community.ReportCheck
import eu.lelaps.core.data.db.CommunityStatus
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
        private val community: CommunityRepository,
    ) : ViewModel() {
        private val calls = events.recent(RECENT).map { list -> list.filter { it.kind == EventKind.CALL } }

        val recent: StateFlow<List<ProtectionEvent>> =
            calls
                .map { list -> list.distinctBy { it.subject }.take(SHOW) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        /** Numbers that really called this phone: only these can be shared (Phase 19a). */
        val calledNumbers: StateFlow<Set<String>> =
            calls
                .map { list -> list.map { it.subject }.toSet() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

        val reportedNumbers: StateFlow<List<ReportedNumber>> =
            reported.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val shared: StateFlow<Map<String, CommunityStatus>> =
            community
                .all()
                .map { list -> list.associate { it.number to it.status } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

        val communityAvailable: Boolean get() = community.available

        val companies: List<String> get() = rules.rules.value?.region?.companies.orEmpty()

        fun report(e164: String) = viewModelScope.launch { reported.upsert(ReportedNumber(e164, clock.nowMillis())) }

        fun unreport(e164: String) = viewModelScope.launch { reported.delete(e164) }

        fun share(
            e164: String,
            reason: Reason,
            company: String?,
        ) = viewModelScope.launch { community.share(e164, reason, company) }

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

/** F5/F6: recent unknown callers, report a number, my reported numbers, "Protect the community" (Phase 19a). */
@Composable
fun CallsScreen(viewModel: CallsViewModel = hiltViewModel()) {
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val reported by viewModel.reportedNumbers.collectAsStateWithLifecycle()
    val called by viewModel.calledNumbers.collectAsStateWithLifecycle()
    val shared by viewModel.shared.collectAsStateWithLifecycle()
    val reportedSet = reported.map { it.number }.toSet()
    var typed by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<String?>(null) }

    fun canShare(n: String) = viewModel.communityAvailable && CommunityShare.canShare(n, called, shared[n])

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.calls_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.calls_body), style = MaterialTheme.typography.bodyMedium)
        }
        item { RepeatCallSection() }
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
                Column(Modifier.weight(1f)) {
                    Text(NumberRules.display(e.subject), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.timeMillis)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (e.subject !in reportedSet) {
                    OutlinedButton(onClick = {
                        viewModel.report(e.subject)
                        if (canShare(e.subject)) sharing = e.subject
                    }) { Text(stringResource(R.string.call_report_action)) }
                }
            }
        }
        item { Text(stringResource(R.string.calls_reported), style = MaterialTheme.typography.titleMedium) }
        items(reported, key = { "p" + it.number }) { r ->
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(NumberRules.display(r.number), Modifier.weight(1f))
                    IconButton(onClick = { viewModel.unreport(r.number) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.calls_unreport))
                    }
                }
                ShareState(
                    status = shared[r.number],
                    canShare = canShare(r.number),
                    onShare = { sharing = r.number },
                )
            }
        }
    }
    sharing?.let { number ->
        ShareDialog(
            number = number,
            companies = viewModel.companies,
            onSend = { reason, company ->
                viewModel.share(number, reason, company)
                sharing = null
            },
            onDismiss = { sharing = null },
        )
    }
}

@Composable
private fun ShareState(
    status: CommunityStatus?,
    canShare: Boolean,
    onShare: () -> Unit,
) {
    when {
        canShare ->
            FilledTonalButton(onClick = onShare) {
                Icon(Icons.Filled.Groups, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_action))
            }
        status == CommunityStatus.SENT ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = LelapsTheme.risk.main(RiskLevel.SAFE))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_sent), style = MaterialTheme.typography.bodySmall)
            }
        status == CommunityStatus.PENDING ->
            Text(stringResource(R.string.share_pending), style = MaterialTheme.typography.bodySmall)
        else -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareDialog(
    number: String,
    companies: List<String>,
    onSend: (Reason, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by remember { mutableStateOf<Reason?>(null) }
    var company by remember { mutableStateOf("") }
    val nameOk = company.isBlank() || ReportCheck.isName(company)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Groups, contentDescription = null) },
        title = { Text(stringResource(R.string.share_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(NumberRules.display(number), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.share_body))
                Text(stringResource(R.string.share_question), style = MaterialTheme.typography.titleSmall)
                REASONS.forEach { (r, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == r, onClick = null)
                        Text(stringResource(label), Modifier.padding(start = 8.dp))
                    }
                }
                if (reason == Reason.COMPANY) {
                    if (companies.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            companies.forEach { c ->
                                FilterChip(selected = company == c, onClick = { company = c }, label = { Text(c) })
                            }
                        }
                    }
                    OutlinedTextField(
                        value = company,
                        onValueChange = { company = it.take(ReportCheck.MAX_NAME) },
                        label = { Text(stringResource(R.string.share_company_hint)) },
                        isError = !nameOk,
                        supportingText = { if (!nameOk) Text(stringResource(R.string.share_company_bad)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(stringResource(R.string.share_what), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = reason != null && nameOk,
                onClick = { reason?.let { onSend(it, company) } },
            ) { Text(stringResource(R.string.share_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.share_not_now)) } },
    )
}

private val REASONS =
    listOf(
        Reason.SCAM to R.string.share_reason_scam,
        Reason.SALES to R.string.share_reason_sales,
        Reason.COMPANY to R.string.share_reason_company,
        Reason.OTHER to R.string.share_reason_other,
    )
