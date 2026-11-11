package eu.lelaps.core.ui.status

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eu.lelaps.core.common.Log

@Composable
fun UiText.resolve(): String =
    when (this) {
        is UiText.Plain -> value
        is UiText.Res -> if (arg == null) stringResource(id) else stringResource(id, arg)
    }

fun UiText.resolve(context: Context): String =
    when (this) {
        is UiText.Plain -> value
        is UiText.Res -> if (arg == null) context.getString(id) else context.getString(id, arg)
    }

/** Opens a settings page or screen; falls back to the main settings page when the phone has no such page. */
fun Context.openSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w("Open", "page not found, opening settings", e)
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (e2: ActivityNotFoundException) {
            Log.w("Open", "no settings app", e2)
        }
    }
}
