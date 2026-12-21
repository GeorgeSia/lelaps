package eu.lelaps.feature.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.rules.Contact
import eu.lelaps.core.rules.localized
import eu.lelaps.core.ui.DeepLink
import eu.lelaps.core.ui.components.AlertCard
import eu.lelaps.core.ui.status.openSafely
import javax.inject.Inject

object HelpRoutes {
    const val SCAMMED = "help/scammed"
    const val NEWS = "help/news"
    const val FEEDBACK = "help/feedback"

    /** Phase 32: what to do after known spyware (also opened from alerts). */
    const val SPYWARE = DeepLink.SPYWARE_HELP

    /** Phase 32: what to do about a stalkerware app (also opened from alerts). */
    const val STALKERWARE = DeepLink.STALKERWARE_HELP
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
    ) : ViewModel()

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

/**
 * Phase 32: known spyware was blocked or found. Calm steps: remove, update and restart, harden, free expert help,
 * keep the proof. "Tried", not "infected": a link preview can reach the same addresses.
 */
@Composable
fun SpywareHelpScreen(onPhoneCheck: () -> Unit) {
    val context = LocalContext.current
    HelpPage(R.string.spy_help_title, R.string.spy_help_body) {
        Step(1, R.string.spy_help_remove, R.string.spy_help_remove_text) {
            OutlinedButton(onClick = onPhoneCheck) { Text(stringResource(R.string.spy_help_phone_check)) }
        }
        Step(2, R.string.spy_help_update, R.string.spy_help_update_text)
        Step(3, R.string.spy_help_harden, R.string.spy_help_harden_text) {
            OutlinedButton(onClick = onPhoneCheck) { Text(stringResource(R.string.spy_help_phone_check)) }
        }
        Step(4, R.string.spy_help_expert, R.string.spy_help_expert_text) {
            Button(onClick = { context.openSafely(Intent(Intent.ACTION_VIEW, Uri.parse(ACCESS_NOW_HELPLINE))) }) {
                Text(stringResource(R.string.spy_help_expert_open))
            }
        }
        Step(5, R.string.spy_help_proof, R.string.spy_help_proof_text)
    }
}

/**
 * Phase 32: an app that can share location, messages or calls with another person. Safety first: removing it can
 * warn the person who installed it, so help comes before removal.
 */
@Composable
fun StalkerwareHelpScreen(
    onPhoneCheck: () -> Unit,
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val rules by viewModel.rules.rules.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val greece = rules?.region?.country == "GR"
    HelpPage(R.string.stalk_help_title, R.string.stalk_help_body) {
        Step(1, R.string.stalk_help_yours, R.string.stalk_help_yours_text) {
            OutlinedButton(onClick = onPhoneCheck) { Text(stringResource(R.string.spy_help_phone_check)) }
        }
        Step(2, R.string.stalk_help_safety, R.string.stalk_help_safety_text)
        Step(
            3,
            R.string.stalk_help_get_help,
            if (greece) R.string.stalk_help_get_help_gr else R.string.stalk_help_get_help_text,
        ) {
            Button(onClick = { context.dial(EMERGENCY) }) { Text(stringResource(R.string.scammed_call, EMERGENCY)) }
            if (greece) {
                OutlinedButton(onClick = { context.dial(SOS_GREECE) }) {
                    Text(stringResource(R.string.scammed_call, SOS_GREECE))
                }
            }
        }
        Step(4, R.string.stalk_help_safe, R.string.stalk_help_safe_text) {
            OutlinedButton(onClick = onPhoneCheck) { Text(stringResource(R.string.spy_help_phone_check)) }
        }
        OutlinedButton(onClick = { context.openSafely(Intent(Intent.ACTION_VIEW, Uri.parse(STOP_STALKERWARE))) }) {
            Text(stringResource(R.string.stalk_help_more))
        }
    }
}

@Composable
private fun HelpPage(
    title: Int,
    body: Int,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
        content()
    }
}

/** Free, 24/7 digital security help for people at risk (checked 2026-12-21). */
private const val ACCESS_NOW_HELPLINE = "https://www.accessnow.org/help/"

/** Coalition Against Stalkerware: help for people who find stalkerware. */
private const val STOP_STALKERWARE = "https://stopstalkerware.org/"
private const val EMERGENCY = "112"

/** Greece: SOS line for women facing violence, 24/7 (General Secretariat for Equality). */
private const val SOS_GREECE = "15900"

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
