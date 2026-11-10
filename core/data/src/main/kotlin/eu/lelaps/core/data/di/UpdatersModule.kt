package eu.lelaps.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.core.data.rules.DailyUpdater
import eu.lelaps.core.data.rules.PackUpdater
import eu.lelaps.core.data.rules.RulesProvider

@Module
@InstallIn(SingletonComponent::class)
object UpdatersModule {
    @Provides
    @IntoSet
    fun packs(rules: RulesProvider): DailyUpdater = PackUpdater(rules)
}
