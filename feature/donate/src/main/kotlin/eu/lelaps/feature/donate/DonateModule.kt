package eu.lelaps.feature.donate

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DonateModule {
    @Binds
    abstract fun billing(impl: PlayDonationBilling): DonationBilling

    @Binds
    abstract fun thanks(impl: PrefsThanksStore): ThanksStore
}
