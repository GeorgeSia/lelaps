package eu.lelaps.feature.calls

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.alerts.NotificationWatcher
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep

@Module
@InstallIn(SingletonComponent::class)
object CallsModule {
    @Provides
    @IntoSet
    fun step(): SetupStep = CallSetupStep()

    @Provides
    @IntoSet
    fun component(
        @ApplicationContext context: Context,
    ): ProtectionComponent = CallComponent(context)

    /** Phase 29: repeated calls from chosen people ring through silent mode. */
    @Provides
    @IntoSet
    fun repeatCalls(watcher: RepeatCallWatcher): NotificationWatcher = watcher
}
