package eu.lelaps.feature.messages

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.data.db.SuspiciousMessage
import eu.lelaps.core.data.db.SuspiciousMessageDao
import eu.lelaps.core.rules.Brand
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.EntryCard
import eu.lelaps.core.ui.components.icon
import eu.lelaps.core.ui.text.openDialer
import eu.lelaps.core.ui.text.text
import eu.lelaps.core.ui.text.textRes
import eu.lelaps.core.ui.theme.LelapsTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import javax.inject.Inject
import eu.lelaps.core.ui.R as CoreR

object MessageRoutes {
    const val QR = "check/qr"
    const val SUSPICIOUS = eu.lelaps.core.ui.DeepLink.SUSPICIOUS_MESSAGES
    const val TRIAL = "settings/message-trial"
}

sealed interface CheckState {
    data object Idle : CheckState

    data object Running : CheckState

    data class Done(
        val analysis: Analysis,
    ) : CheckState
}

@HiltViewModel
class CheckViewModel
    @Inject
    constructor(
        private val analyzer: MessageAnalyzer,
        private val dispatchers: DispatcherProvider,
    ) : ViewModel() {
        private val state = MutableStateFlow<CheckState>(CheckState.Idle)
        val result: StateFlow<CheckState> = state.asStateFlow()

        /** [expandLinks] is for this check only; it is never saved (security check M5). */
        fun check(
            text: String,
            expandLinks: Boolean,
        ) {
            if (text.isBlank()) return
            state.value = CheckState.Running
            viewModelScope.launch {
                // Off the main thread: a long text must not freeze the screen (security check L5).
                val analysis = withContext(dispatchers.default) { analyzer.analyze(text, allowExpand = expandLinks) }
                state.value = CheckState.Done(analysis)
            }
        }

        fun reset() {
            state.value = CheckState.Idle
        }
    }

/** plan F11: "Check this" — paste or share a message, email or link. */
@Composable
fun CheckScreen(
    onScanQr: (() -> Unit)?,
    onSuspicious: (() -> Unit)?,
    initial: String = "",
    viewModel: CheckViewModel = hiltViewModel(),
) {
    var text by rememberSaveable { mutableStateOf(CheckInput.limit(initial)) }
    var cut by rememberSaveable { mutableStateOf(CheckInput.isCut(initial)) }
    // Off for every new check: short links are opened only when the user ticks the box and taps Check.
    var expand by rememberSaveable { mutableStateOf(false) }
    val result by viewModel.result.collectAsStateWithLifecycle()
    LaunchedEffect(initial) {
        if (initial.isNotBlank()) viewModel.check(CheckInput.limit(initial), expandLinks = false)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.check_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.check_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = text,
            onValueChange = {
                cut = CheckInput.isCut(it)
                text = CheckInput.limit(it)
                viewModel.reset()
            },
            label = { Text(stringResource(R.string.check_hint)) },
            // Simple line breaking: the default one takes seconds on a long text with no spaces (security check L5).
            textStyle = LocalTextStyle.current.copy(lineBreak = LineBreak.Simple),
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )
        if (cut) {
            val max =
                NumberFormat.getIntegerInstance(
                    LocalConfiguration.current.locales[0],
                ).format(CheckInput.MAX_CHARS)
            Text(stringResource(R.string.check_text_cut, max), style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = expand, onCheckedChange = { expand = it })
            Text(stringResource(R.string.check_expand), style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = {
            viewModel.check(text, expand)
            // The tick counts for this one check only (security check M5).
            expand = false
        }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.check_button))
        }
        ResultView(result)
        if (onScanQr != null) {
            EntryCard(
                stringResource(R.string.qr_title),
                stringResource(R.string.qr_body),
                Icons.Filled.QrCodeScanner,
                onScanQr,
            )
        }
        if (onSuspicious != null) {
            EntryCard(
                stringResource(R.string.susp_title),
                stringResource(R.string.susp_body),
                Icons.Filled.Mail,
                onSuspicious,
            )
        }
    }
}

@Composable
fun ResultView(result: CheckState) {
    when (result) {
        CheckState.Idle -> Unit
        CheckState.Running -> CircularProgressIndicator()
        is CheckState.Done -> {
            val v = result.analysis.verdict
            val title =
                stringResource(
                    when (v.level) {
                        RiskLevel.SAFE -> R.string.check_result_safe
                        RiskLevel.CAUTION -> R.string.check_result_caution
                        RiskLevel.DANGER -> R.string.check_result_danger
                    },
                )
            val reasons = v.reasons.map { stringResource(it.textRes()) }
            val context = LocalContext.current
            val company = result.analysis.company
            val action = v.action.text(context, company?.name, company?.phone)
            AlertCard(
                level = v.level,
                title = title,
                body =
                    (
                        listOfNotNull(action) +
                            reasons.map {
                                "• $it"
                            }
                    ).joinToString("\n").ifBlank { stringResource(R.string.check_result_safe_body) },
            )
            company?.phone?.takeIf { v.action == UserAction.CALL_COMPANY }?.let { CallCompanyButton(company.name, it) }
            result.analysis.links.forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        l.verdict.level.icon(),
                        contentDescription = null,
                        tint = LelapsTheme.risk.main(l.verdict.level),
                    )
                    Text(
                        " " + l.url.displayHost + (l.expandedTo?.let { " → " + it.displayHost } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Opens the phone app with the company's official number (Phase 23.4). */
@Composable
fun CallCompanyButton(
    name: String,
    phone: String,
) {
    val context = LocalContext.current
    Button(onClick = { openDialer(context, phone) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Call, contentDescription = null)
        Text(" " + stringResource(CoreR.string.call_company_button, name))
    }
}

/** Share target: "Share → Lelaps" from any app. */
@AndroidEntryPoint
class CheckShareActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared =
            listOfNotNull(
                intent?.getStringExtra(Intent.EXTRA_SUBJECT),
                intent?.getStringExtra(Intent.EXTRA_TEXT),
                intent?.dataString,
            ).joinToString("\n")
        setContent {
            LelapsTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    CheckScreen(onScanQr = null, onSuspicious = null, initial = shared)
                }
            }
        }
    }
}

@HiltViewModel
class SuspiciousViewModel
    @Inject
    constructor(
        private val dao: SuspiciousMessageDao,
        private val analyzer: MessageAnalyzer,
    ) : ViewModel() {
        val messages: StateFlow<List<SuspiciousMessage>> =
            dao.all().stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                emptyList(),
            )

        /** Message id → company with an official number (Phase 23.4). */
        val companies: StateFlow<Map<Long, Brand>> =
            dao
                .all()
                .map { list ->
                    list
                        .mapNotNull { m -> analyzer.companyWithPhone(m.sender, m.text)?.let { m.id to it } }
                        .toMap()
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

        fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    }

/** plan §5 "Suspicious messages" list. */
@Composable
fun SuspiciousMessagesScreen(viewModel: SuspiciousViewModel = hiltViewModel()) {
    val list by viewModel.messages.collectAsStateWithLifecycle()
    val companies by viewModel.companies.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.susp_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.susp_body), style = MaterialTheme.typography.bodyMedium)
        }
        if (list.isEmpty()) item { Text(stringResource(R.string.susp_empty)) }
        items(list, key = { it.id }) { m ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(m.level.icon(), contentDescription = null, tint = LelapsTheme.risk.main(m.level))
                        Text(" " + m.sender, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(m.receivedAt)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(m.text, style = MaterialTheme.typography.bodyMedium)
                    m.reasons.forEach {
                        Text("• " + stringResource(it.textRes()), style = MaterialTheme.typography.bodySmall)
                    }
                    companies[m.id]?.let { c -> c.phone?.let { CallCompanyButton(c.name, it) } }
                    // Lelaps cannot delete the real message (only the SMS app can): say what removing does.
                    Text(
                        stringResource(R.string.susp_still_there),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { viewModel.delete(m.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(" " + stringResource(R.string.susp_delete))
                    }
                }
            }
        }
    }
}
