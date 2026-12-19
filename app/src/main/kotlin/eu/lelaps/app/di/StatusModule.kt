package eu.lelaps.app.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import eu.lelaps.core.alerts.NotificationWatcher
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep

@Module
@InstallIn(SingletonComponent::class)
interface StatusModule {
    @Multibinds
    fun components(): Set<ProtectionComponent>

    @Multibinds
    fun setupSteps(): Set<SetupStep>

    @Multibinds
    fun notificationWatchers(): Set<NotificationWatcher>
}
