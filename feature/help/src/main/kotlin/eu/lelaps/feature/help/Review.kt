package eu.lelaps.feature.help

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.alerts.AlertHistory
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Phase 25.3: Google's rating window is asked once, after two weeks of use, never right after a danger alert. */
object ReviewRule {
    const val MIN_USE_MS = 14L * 24 * 60 * 60 * 1000
    const val QUIET_AFTER_DANGER_MS = 24L * 60 * 60 * 1000

    fun shouldAsk(
        installedAt: Long,
        now: Long,
        alreadyAsked: Boolean,
        lastDangerAt: Long,
    ): Boolean = !alreadyAsked && now - installedAt >= MIN_USE_MS && now - lastDangerAt > QUIET_AFTER_DANGER_MS
}

@Singleton
class ReviewPrompt
    @Inject
    constructor(
        private val settings: SettingsRepository,
        @param:ApplicationContext private val context: Context,
    ) {
        /** Called when Home opens. Google decides if the window really shows (it has its own limits). */
        suspend fun maybeAsk(activity: Activity) {
            val installedAt =
                try {
                    context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
                } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                    Log.w(TAG, "install time unknown", e)
                    return
                }
            val ok =
                ReviewRule.shouldAsk(
                    installedAt = installedAt,
                    now = System.currentTimeMillis(),
                    alreadyAsked = settings.current().reviewAsked,
                    lastDangerAt = AlertHistory.lastDangerAt(context),
                )
            if (!ok) return
            settings.update { it.copy(reviewAsked = true) }
            try {
                val manager = ReviewManagerFactory.create(activity)
                manager.launchReview(activity, manager.requestReview())
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // No Play Store, no account, or Google said no: the Settings button still works.
                Log.i(TAG, "rating window not shown: ${e.javaClass.simpleName}")
            }
        }

        private companion object {
            const val TAG = "Review"
        }
    }

/** Settings button: the app's page in the Play Store (or in the browser without the Store). */
fun openPlayPage(context: Context) {
    val id = context.packageName
    val store = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(store)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
