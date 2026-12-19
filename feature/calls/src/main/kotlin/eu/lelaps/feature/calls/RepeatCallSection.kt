package eu.lelaps.feature.calls

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.settings.PickedPerson
import eu.lelaps.core.data.settings.RepeatCallSettings
import eu.lelaps.core.data.settings.RepeatCallers
import eu.lelaps.core.data.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RepeatCallViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
    ) : ViewModel() {
        val state: StateFlow<RepeatCallSettings> =
            settings.settings
                .map { it.repeatCalls }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RepeatCallSettings())

        private fun change(transform: (RepeatCallSettings) -> RepeatCallSettings) =
            viewModelScope.launch { settings.update { it.copy(repeatCalls = transform(it.repeatCalls)) } }

        fun setWho(who: RepeatCallers) = change { it.copy(who = who) }

        fun add(person: PickedPerson) =
            change { s ->
                val key = RepeatCallRule.key(person.name)
                s.copy(people = s.people.filterNot { RepeatCallRule.key(it.name) == key } + person)
            }

        fun remove(person: PickedPerson) = change { it.copy(people = it.people - person) }

        fun setMinutes(minutes: Int) =
            change {
                it.copy(minutes = minutes.coerceIn(RepeatCallSettings.MIN_MINUTES, RepeatCallSettings.MAX_MINUTES))
            }

        fun turnOnAgain(name: String) = change { it.copy(skip = it.skip - name) }
    }

/** Phase 29 choice, shown in the first setup and on the Calls screen. */
@Composable
fun RepeatCallSection(viewModel: RepeatCallViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(listenerOn(context)) }
    var contactsRefused by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<RepeatCallers?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notifications = listenerOn(context) }

    val pick =
        rememberLauncherForActivityResult(PickPhone()) { uri ->
            uri?.let { readPicked(context, it) }?.let(viewModel::add)
        }
    val askContacts =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            val who = asking
            asking = null
            contactsRefused = !ok
            if (ok && who != null) viewModel.setWho(who)
        }

    fun choose(who: RepeatCallers) {
        val needsBook = who == RepeatCallers.FAVORITES || who == RepeatCallers.ALL
        if (needsBook && !hasContacts(context)) {
            asking = who
            askContacts.launch(Manifest.permission.READ_CONTACTS)
        } else {
            contactsRefused = false
            viewModel.setWho(who)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.repeat_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.repeat_body, s.window()), style = MaterialTheme.typography.bodyMedium)
        if (s.who != RepeatCallers.OFF && !notifications) {
            Text(
                stringResource(R.string.repeat_needs_notifications),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = { openListenerSettings(context) }) { Text(stringResource(R.string.repeat_allow)) }
        }
        CHOICES.forEach { (who, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = s.who == who, role = Role.RadioButton, onClick = { choose(who) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = s.who == who, onClick = null)
                Text(stringResource(label), Modifier.padding(start = 8.dp))
            }
        }
        if (contactsRefused) {
            Text(stringResource(R.string.repeat_needs_contacts), style = MaterialTheme.typography.bodySmall)
        }
        if (s.who == RepeatCallers.PICKED) {
            if (s.people.isEmpty()) Text(stringResource(R.string.repeat_none_picked))
            s.people.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, Modifier.weight(1f))
                    IconButton(onClick = { viewModel.remove(p) }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.repeat_remove, p.name))
                    }
                }
            }
            OutlinedButton(onClick = { pick.launch(Unit) }) { Text(stringResource(R.string.repeat_add)) }
        }
        if (s.who != RepeatCallers.OFF) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { viewModel.setMinutes(s.window() - 1) },
                    enabled = s.window() > RepeatCallSettings.MIN_MINUTES,
                ) { Text("−", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleLarge) }
                Text(stringResource(R.string.repeat_minutes, s.window()))
                TextButton(
                    onClick = { viewModel.setMinutes(s.window() + 1) },
                    enabled = s.window() < RepeatCallSettings.MAX_MINUTES,
                ) { Text("+", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleLarge) }
            }
        }
        s.skip.forEach { name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.repeat_skipped, name), Modifier.weight(1f))
                TextButton(onClick = { viewModel.turnOnAgain(name) }) {
                    Text(stringResource(R.string.repeat_turn_on_again))
                }
            }
        }
    }
}

private val CHOICES =
    listOf(
        RepeatCallers.OFF to R.string.repeat_off,
        RepeatCallers.PICKED to R.string.repeat_picked,
        RepeatCallers.FAVORITES to R.string.repeat_favorites,
        RepeatCallers.ALL to R.string.repeat_all,
    )

private fun listenerOn(context: Context) =
    context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

private fun hasContacts(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

private fun openListenerSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** Android's own contact picker: Lelaps sees only the person picked, with no contacts permission. */
private class PickPhone : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(
        context: Context,
        input: Unit,
    ) = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Uri? = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}

private fun readPicked(
    context: Context,
    uri: Uri,
): PickedPerson? =
    try {
        context.contentResolver
            .query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                null,
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                val name = c.getString(0)?.trim().orEmpty()
                if (name.isEmpty()) null else PickedPerson(name, c.getString(1).orEmpty())
            }
    } catch (e: SecurityException) {
        Log.w("RepeatCalls", "picked contact not readable", e)
        null
    }
