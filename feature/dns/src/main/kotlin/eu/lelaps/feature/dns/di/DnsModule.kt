package eu.lelaps.feature.dns.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.common.Clock
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import eu.lelaps.feature.dns.service.DnsController
import eu.lelaps.feature.dns.service.DnsStatusHolder
import eu.lelaps.feature.dns.service.VpnSetupStep
import eu.lelaps.feature.dns.service.WebProtectionComponent

@Module
@InstallIn(SingletonComponent::class)
object DnsModule {
    @Provides
    @IntoSet
    fun setupStep(controller: DnsController): SetupStep = VpnSetupStep(controller)

    @Provides
    @IntoSet
    fun component(
        status: DnsStatusHolder,
        settings: SettingsRepository,
        lists: ListStore,
        clock: Clock,
    ): ProtectionComponent = WebProtectionComponent(status, settings, lists, clock)
}
