package eu.lelaps.feature.privacy

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

fun AccessGroup.titleRes(): Int =
    when (this) {
        AccessGroup.LOCATION_ALWAYS -> R.string.access_location_always
        AccessGroup.LOCATION_IN_USE -> R.string.access_location_in_use
        AccessGroup.CAMERA -> R.string.access_camera
        AccessGroup.MICROPHONE -> R.string.access_microphone
        AccessGroup.CONTACTS -> R.string.access_contacts
        AccessGroup.SMS -> R.string.access_sms
        AccessGroup.CALL_LOG -> R.string.access_call_log
        AccessGroup.PHOTOS -> R.string.access_photos
        AccessGroup.NOTIFICATIONS -> R.string.access_notifications
        AccessGroup.SCREEN -> R.string.access_screen
    }

private fun AccessGroup.bodyRes(): Int =
    when (this) {
        AccessGroup.LOCATION_ALWAYS -> R.string.access_location_always_body
        AccessGroup.LOCATION_IN_USE -> R.string.access_location_in_use_body
        AccessGroup.CAMERA -> R.string.access_camera_body
        AccessGroup.MICROPHONE -> R.string.access_microphone_body
        AccessGroup.CONTACTS -> R.string.access_contacts_body
        AccessGroup.SMS -> R.string.access_sms_body
        AccessGroup.CALL_LOG -> R.string.access_call_log_body
        AccessGroup.PHOTOS -> R.string.access_photos_body
        AccessGroup.NOTIFICATIONS -> R.string.access_notifications_body
        AccessGroup.SCREEN -> R.string.access_screen_body
    }

private fun AccessGroup.icon(): ImageVector =
    when (this) {
        AccessGroup.LOCATION_ALWAYS -> Icons.Filled.MyLocation
        AccessGroup.LOCATION_IN_USE -> Icons.Filled.LocationOn
        AccessGroup.CAMERA -> Icons.Filled.CameraAlt
        AccessGroup.MICROPHONE -> Icons.Filled.Mic
        AccessGroup.CONTACTS -> Icons.Filled.Contacts
        AccessGroup.SMS -> Icons.Filled.Sms
        AccessGroup.CALL_LOG -> Icons.Filled.History
        AccessGroup.PHOTOS -> Icons.Filled.Photo
        AccessGroup.NOTIFICATIONS -> Icons.Filled.Notifications
        AccessGroup.SCREEN -> Icons.Filled.Visibility
    }

/** Notification access and accessibility have their own Android lists; other access is on the app's page. */
private fun changeIntent(
    group: AccessGroup,
    pkg: String,
): Intent =
    when (group) {
        AccessGroup.NOTIFICATIONS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        AccessGroup.SCREEN -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        else -> appSettings(pkg)
    }

/** Home: one row per kind of access with the number of apps; a tap opens that group. */
@Composable
fun WhoCanSeeCard(
    onOpen: (AccessGroup) -> Unit,
    viewModel: AccessViewModel = hiltViewModel(),
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(
                stringResource(R.string.access_card_body),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val s = summary
            when {
                s == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                s.isEmpty() ->
                    Text(
                        stringResource(R.string.access_none),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                else ->
                    s.forEach { (group, apps) ->
                        AccessRow(group, apps.size) { onOpen(group) }
                    }
            }
        }
    }
}

@Composable
private fun AccessRow(
    group: AccessGroup,
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(group.icon(), contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(group.titleRes()),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(pluralStringResource(R.plurals.access_apps, count, count), style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

/** All groups, or only [only]: each app with "Change" (its Android settings page). */
@Composable
fun AccessScreen(
    only: AccessGroup? = null,
    viewModel: AccessViewModel = hiltViewModel(),
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                stringResource(only?.titleRes() ?: R.string.access_section_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(only?.bodyRes() ?: R.string.access_card_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val s = summary
        when {
            s == null -> item { CircularProgressIndicator() }
            else -> {
                val groups = if (only == null) s.keys.toList() else listOf(only)
                groups.forEach { group ->
                    val apps = s[group].orEmpty()
                    if (only == null) {
                        item(key = "title:$group") {
                            Text(
                                stringResource(group.titleRes()),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                            )
                        }
                    }
                    if (apps.isEmpty()) {
                        item(key = "none:$group") { Text(stringResource(R.string.access_none_in_group)) }
                    }
                    items(apps, key = { "$group:${it.packageName}" }) { app ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { context.openSafe(changeIntent(group, app.packageName)) }) {
                                    Text(stringResource(R.string.access_change))
                                }
                            }
                        }
                    }
                }
                item {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(stringResource(R.string.access_footer), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
