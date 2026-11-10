package eu.lelaps.app.setup

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.app.R
import eu.lelaps.core.alerts.AndroidAlertNotifier
import eu.lelaps.core.ui.status.SetupStep

/** Notifications come first: every protection warns through them. */
class NotificationsStep : SetupStep {
    override val id = "notifications"
    override val order = 0
    override val title = R.string.step_notifications_title
    override val body = R.string.step_notifications_body

    override fun isDone(context: Context) = AndroidAlertNotifier.canNotify(context)

    override fun start(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS) &&
            !activity.getSharedPreferences("setup", Context.MODE_PRIVATE).getBoolean(ASKED, false)
        ) {
            activity.getSharedPreferences("setup", Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            activity.startActivity(
                Intent(
                    Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                ).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName),
            )
        }
    }

    private companion object {
        const val ASKED = "notifications_asked"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object SetupModule {
    @Provides
    @IntoSet
    fun notifications(): SetupStep = NotificationsStep()
}
