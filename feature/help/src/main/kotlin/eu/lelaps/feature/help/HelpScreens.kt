package eu.lelaps.feature.help

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.localized
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.components.StatusHeader
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.theme.LelapsTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

object HelpRoutes {
    const val SCAMMED = "help/scammed"
    const val NEWS = "help/news"
    const val SCORE = "help/score"
}

@Composable
private fun lang(): String =
    ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalConfiguration.current)[0]?.language ?: "en"

private fun Context.dial(number: String) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (_: ActivityNotFoundException) {
        // No phone app (tablet): the number is shown on screen anyway.
    }
}

@HiltViewModel
class HelpViewModel
    @Inject
    constructor(
        val rules: RulesProvider,
        private val components: Set<@JvmSuppressWildcards ProtectionComponent>,
    ) : ViewModel() {
        private val state = MutableStateFlow<SecurityScore?>(null)
        val score: StateFlow<SecurityScore?> = state.asStateFlow()

        fun loadScore() = viewModelScope.launch { state.value = ScoreRules.current(components) }
    }

/** plan F26: "I got scammed" — steps in order, with local contacts from the country pack. */
@Composable
fun ScammedScreen(
    onPasswords: () -> Unit,
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val rules by viewModel.rules.rules.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lang = lang()
    val contacts = rules?.region?.contacts
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.scammed_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.scammed_body), style = MaterialTheme.typography.bodyLarge)
        Step(1, R.string.scammed_step_bank, R.string.scammed_step_bank_text)
        Step(2, R.string.scammed_step_cards, R.string.scammed_step_cards_text)
        Step(3, R.string.scammed_step_passwords, R.string.scammed_step_passwords_text) {
            OutlinedButton(onClick = onPasswords) { Text(stringResource(R.string.scammed_check_passwords)) }
        }
        Step(4, R.string.scammed_step_police, R.string.scammed_step_police_text) {
            listOfNotNull(contacts?.cyberCrime, contacts?.police).forEach { c -> ContactButtons(c, lang) }
        }
        Step(5, R.string.scammed_step_evidence, R.string.scammed_step_evidence_text)
        Step(6, R.string.scammed_step_family, R.string.scammed_step_family_text)
        contacts?.consumer?.let { c ->
            Text(stringResource(R.string.scammed_more), style = MaterialTheme.typography.titleMedium)
            ContactButtons(c, lang)
        }
    }
}

@Composable
private fun ContactButtons(
    c: Contact,
    lang: String,
) {
    val context = LocalContext.current
    Text(c.name.localized(lang), style = MaterialTheme.typography.bodyMedium)
    c.phone?.let { n ->
        Button(onClick = { context.dial(n) }) { Text(stringResource(R.string.scammed_call, n)) }
    }
    c.email?.let { e ->
        OutlinedButton(onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$e")))
            } catch (_: ActivityNotFoundException) {
                // No email app.
            }
        }) { Text(e) }
    }
}

@Composable
private fun Step(
    number: Int,
    title: Int,
    text: Int,
    extra: @Composable () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$number. " + stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            extra()
        }
    }
}

/** plan F29: short alerts about new scam waves (country pack). */
@Composable
fun NewsScreen(viewModel: HelpViewModel = hiltViewModel()) {
    val rules by viewModel.rules.rules.collectAsStateWithLifecycle()
    val lang = lang()
    val news = rules?.region?.news.orEmpty().sortedByDescending { it.date }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.news_title), style = MaterialTheme.typography.headlineSmall)
        if (news.isEmpty()) Text(stringResource(R.string.news_empty))
        news.forEach { n ->
            AlertCard(RiskLevel.CAUTION, n.title.localized(lang), n.date + "\n" + n.body.localized(lang))
        }
    }
}

/** plan F28: security score with the top fixes. */
@Composable
fun ScoreScreen(viewModel: HelpViewModel = hiltViewModel()) {
    val score by viewModel.score.collectAsStateWithLifecycle()
    val activity: Activity? = LocalActivity.current
    LaunchedEffect(Unit) { viewModel.loadScore() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.score_title), style = MaterialTheme.typography.headlineSmall)
        val s = score
        if (s == null) {
            CircularProgressIndicator()
        } else {
            val level =
                when {
                    s.score >= 90 -> RiskLevel.SAFE
                    s.score >= 60 -> RiskLevel.CAUTION
                    else -> RiskLevel.DANGER
                }
            StatusHeader(level, stringResource(R.string.score_value, s.score), stringResource(R.string.score_sub))
            if (s.fixes.isEmpty()) Text(stringResource(R.string.score_notice_all_good))
            s.fixes.forEach { (c, st) ->
                AlertCard(
                    level = st.level,
                    title = stringResource(c.title),
                    body = stringResource(st.text),
                    actionLabel = st.fixLabel?.let { stringResource(it) },
                    onAction = st.fix?.let { f -> { activity?.let(f) } },
                )
            }
        }
    }
}

/** Help tab content. */
@Composable
fun HelpHome(
    onScammed: () -> Unit,
    onNews: () -> Unit,
    onScore: () -> Unit,
) {
    val risk = LelapsTheme.risk
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onScammed,
            colors = ButtonDefaults.buttonColors(containerColor = risk.danger, contentColor = risk.onDanger),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.scammed_button), style = MaterialTheme.typography.titleMedium) }
        eu.lelaps.core.ui.components.EntryCard(
            stringResource(R.string.score_title),
            stringResource(R.string.score_entry),
            Icons.Filled.Shield,
            onScore,
        )
        eu.lelaps.core.ui.components.EntryCard(
            stringResource(R.string.news_title),
            stringResource(R.string.news_entry),
            Icons.Filled.Campaign,
            onNews,
        )
    }
}
