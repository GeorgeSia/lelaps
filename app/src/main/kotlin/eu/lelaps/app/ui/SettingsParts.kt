package eu.lelaps.app.ui

import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import eu.lelaps.app.R
import eu.lelaps.core.data.settings.AppResponse
import eu.lelaps.core.data.settings.CallResponse
import eu.lelaps.core.data.settings.LinkResponse
import eu.lelaps.core.data.settings.MessageResponse
import eu.lelaps.core.data.settings.ResponseSettings
import eu.lelaps.core.ui.components.ignoreObscuredTouches
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.core.ui.R as UiR

@Composable
fun <T> RadioGroup(
    @StringRes title: Int,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        options.forEach { (value, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .ignoreObscuredTouches()
                    .selectable(selected = value == selected, onClick = { onSelect(value) }, role = Role.RadioButton)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Text(stringResource(label), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Country: "From my SIM card" or one of many countries, picked in a scrollable dialog (the list is long). */
@Composable
fun CountryChoice(
    countries: List<Pair<String, Int>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val sorted = countries.map { (code, label) -> code to stringResource(label) }.sortedBy { it.second }
    val options = listOf<Pair<String?, String>>(null to stringResource(R.string.country_auto)) + sorted
    val current = options.firstOrNull { it.first == selected }?.second ?: options.first().second
    Column {
        Text(stringResource(R.string.settings_country), style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(current, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.settings_country)) },
            text = {
                LazyColumn(Modifier.selectableGroup()) {
                    items(options, key = { it.first ?: "auto" }) { (value, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .ignoreObscuredTouches()
                                .selectable(
                                    selected = value == selected,
                                    onClick = {
                                        onSelect(value)
                                        open = false
                                    },
                                    role = Role.RadioButton,
                                ).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = value == selected, onClick = null)
                            Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(UiR.string.common_cancel)) }
            },
        )
    }
}

@Composable
fun LanguageChoice(
    current: String?,
    onSelect: (String?) -> Unit,
) {
    RadioGroup(
        title = R.string.settings_language,
        options =
            listOf<Pair<String?, Int>>(
                null to R.string.lang_phone,
                "el" to R.string.lang_el,
                "en" to R.string.lang_en,
            ),
        selected = current,
        onSelect = onSelect,
    )
}

private val callOptions =
    listOf(
        CallResponse.NOTIFY to R.string.resp_call_notify,
        CallResponse.SILENCE_AND_NOTIFY to R.string.resp_call_silence,
        CallResponse.BLOCK to R.string.resp_call_block,
    )

@Composable
fun ResponseChoices(
    responses: ResponseSettings,
    update: ((ResponseSettings) -> ResponseSettings) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        RadioGroup(R.string.resp_known_call, callOptions, responses.knownScamCall) { v ->
            update { it.copy(knownScamCall = v) }
        }
        RadioGroup(R.string.resp_suspicious_call, callOptions, responses.suspiciousCall) { v ->
            update { it.copy(suspiciousCall = v) }
        }
        RadioGroup(R.string.resp_unwanted_call, callOptions, responses.unwantedCall) { v ->
            update { it.copy(unwantedCall = v) }
        }
        RadioGroup(
            R.string.resp_link,
            listOf(LinkResponse.WARN to R.string.resp_link_warn, LinkResponse.BLOCK to R.string.resp_link_block),
            responses.dangerousLink,
        ) { v -> update { it.copy(dangerousLink = v) } }
        RadioGroup(
            R.string.resp_message,
            listOf(
                MessageResponse.MARK to R.string.resp_msg_mark,
                MessageResponse.MOVE_TO_LIST to R.string.resp_msg_list,
            ),
            responses.riskyMessage,
        ) { v -> update { it.copy(riskyMessage = v) } }
        RadioGroup(
            R.string.resp_app,
            listOf(
                AppResponse.ALERT to R.string.resp_app_alert,
                AppResponse.ALERT_AND_UNINSTALL_GUIDE to R.string.resp_app_guide,
            ),
            responses.riskyApp,
        ) { v -> update { it.copy(riskyApp = v) } }
    }
}

/** Setup steps with "Allow" buttons. Re-checks when the user comes back from a system screen. */
@Composable
fun SetupStepList(steps: List<SetupStep>) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        steps.forEach { step ->
            val done = remember(tick) { step.isDone(context) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(step.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(step.body), style = MaterialTheme.typography.bodyMedium)
                    step.notice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                    if (done) {
                        Text("✓ " + stringResource(R.string.setup_done), color = MaterialTheme.colorScheme.primary)
                    } else {
                        Button(onClick = { activity?.let(step::start) }) {
                            Text(stringResource(UiR.string.common_allow))
                        }
                    }
                }
            }
        }
    }
}
