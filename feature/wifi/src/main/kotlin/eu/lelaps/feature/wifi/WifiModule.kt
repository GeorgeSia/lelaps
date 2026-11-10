package eu.lelaps.feature.wifi

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ProtectionComponent

@Module
@InstallIn(SingletonComponent::class)
object WifiModule {
    @Provides
    @IntoSet
    fun component(
        guard: WifiGuard,
        settings: SettingsRepository,
    ): ProtectionComponent = WifiComponent(guard, settings)
}
