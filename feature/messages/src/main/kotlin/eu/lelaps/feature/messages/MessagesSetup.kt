package eu.lelaps.feature.messages

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.core.ui.status.pollingStatus
import kotlinx.coroutines.flow.Flow

object NotificationAccess {
    fun granted(
        context: Context,
    ): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun open(activity: Activity) {
        val intent =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(activity, MessageListenerService::class.java).flattenToString(),
                )
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        try {
            activity.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }
}

class MessagesSetupStep : SetupStep {
    override val id = "messages"
    override val order = 30
    override val title = R.string.msg_step_title
    override val body = R.string.msg_step_body
    override val notice = R.string.msg_step_notice

    override fun isDone(context: Context) = NotificationAccess.granted(context)

    override fun start(activity: Activity) = NotificationAccess.open(activity)
}

class MessagesComponent(
    private val context: Context,
) : ProtectionComponent {
    override val order = 30
    override val title = R.string.msg_component_title
    override val route = MessageRoutes.SUSPICIOUS

    override val status: Flow<ComponentStatus> =
        pollingStatus {
            if (NotificationAccess.granted(context)) {
                ComponentStatus(RiskLevel.SAFE, R.string.msg_status_on)
            } else {
                ComponentStatus(RiskLevel.CAUTION, R.string.msg_status_off, NotificationAccess::open, R.string.msg_fix)
            }
        }
}

@Module
@InstallIn(SingletonComponent::class)
object MessagesModule {
    @Provides
    @IntoSet
    fun step(): SetupStep = MessagesSetupStep()

    @Provides
    @IntoSet
    fun component(
        @ApplicationContext context: Context,
    ): ProtectionComponent = MessagesComponent(context)
}
