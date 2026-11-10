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

@Module
@InstallIn(SingletonComponent::class)
object ListsModule {
    @Provides
    @javax.inject.Singleton
    fun listStore(
        @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
        client: okhttp3.OkHttpClient,
        settings: eu.lelaps.core.data.settings.SettingsRepository,
        dispatchers: eu.lelaps.core.common.DispatcherProvider,
    ): eu.lelaps.core.data.lists.ListStore = eu.lelaps.core.data.lists.ListStore(context, client, settings, dispatchers)

    @Provides
    @IntoSet
    fun listUpdater(
        store: eu.lelaps.core.data.lists.ListStore,
    ): DailyUpdater = eu.lelaps.core.data.lists.ListUpdater(store)
}
