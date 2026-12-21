package eu.lelaps.core.ui

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Opens a screen of the main app from a notification (QA N1). The main screen is exported,
 * so only the routes listed here are accepted; anything else opens Home.
 */
object DeepLink {
    const val EXTRA_ROUTE = "eu.lelaps.extra.ROUTE"
    const val SUSPICIOUS_MESSAGES = "check/suspicious"

    /** "What to do" after known spyware (Phase 32). */
    const val SPYWARE_HELP = "help/spyware"

    /** "What to do" after a stalkerware app (Phase 32). */
    const val STALKERWARE_HELP = "help/stalkerware"

    private val allowed = setOf(SUSPICIOUS_MESSAGES, SPYWARE_HELP, STALKERWARE_HELP)

    /** Route asked for by the last intent, consumed by the navigation once it is ready. */
    val pending = MutableStateFlow<String?>(null)

    fun accept(route: String?): String? = route?.takeIf { it in allowed }

    fun intent(
        context: Context,
        route: String,
    ): Intent? =
        context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.putExtra(EXTRA_ROUTE, route)
            ?.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )

    /** A notification tap that opens [route]. Each route gets its own request code, so the extras stay apart. */
    fun pendingIntent(
        context: Context,
        route: String,
    ): android.app.PendingIntent? =
        intent(context, route)?.let {
            android.app.PendingIntent.getActivity(
                context,
                route.hashCode(),
                it,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
}
