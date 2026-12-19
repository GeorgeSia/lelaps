package eu.lelaps.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.lelaps.app.BuildConfig
import eu.lelaps.app.R

/** "Lelaps 1.2.1" at the end of Home and Settings (user request 2026-12-19). */
@Composable
fun VersionLine() {
    Text(
        stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
