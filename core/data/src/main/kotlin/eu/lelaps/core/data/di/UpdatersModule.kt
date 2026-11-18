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
        keyTrust: eu.lelaps.core.data.rules.KeyTrust,
    ): eu.lelaps.core.data.lists.ListStore =
        eu.lelaps.core.data.lists.ListStore(context, client, settings, dispatchers, keyTrust.data())

    @Provides
    @IntoSet
    fun listUpdater(
        store: eu.lelaps.core.data.lists.ListStore,
    ): DailyUpdater = eu.lelaps.core.data.lists.ListUpdater(store)
}

@Module
@InstallIn(SingletonComponent::class)
object CommunityModule {
    @Provides
    @javax.inject.Singleton
    fun sharedNumbers(
        @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
        client: okhttp3.OkHttpClient,
        config: eu.lelaps.core.data.community.CommunityConfig,
        keyTrust: eu.lelaps.core.data.rules.KeyTrust,
    ): eu.lelaps.core.data.community.SharedNumbers =
        eu.lelaps.core.data.community.SharedNumbers(
            java.io.File(context.filesDir, "community"),
            eu.lelaps.core.data.community.HttpSharedListSource(client, config),
            keyTrust.community(),
        )

    @Provides
    @IntoSet
    fun sharedNumbersUpdater(
        shared: eu.lelaps.core.data.community.SharedNumbers,
        rules: RulesProvider,
        config: eu.lelaps.core.data.community.CommunityConfig,
    ): DailyUpdater = eu.lelaps.core.data.community.SharedNumbersUpdater(shared, rules, config)
}

/** Deletes old local history (privacy policy: domain stats 30 days, events 90 days). */
class CleanupUpdater(
    private val messages: eu.lelaps.core.data.db.SuspiciousMessageDao,
    private val events: eu.lelaps.core.data.db.EventDao,
    private val stats: eu.lelaps.core.data.db.DomainStatDao,
    private val clock: eu.lelaps.core.common.Clock,
) : DailyUpdater {
    override val name = "cleanup"

    override suspend fun update(): Boolean {
        val now = clock.nowMillis()
        events.deleteOlderThan(now - java.util.concurrent.TimeUnit.DAYS.toMillis(EVENT_DAYS))
        messages.deleteOlderThan(now - java.util.concurrent.TimeUnit.DAYS.toMillis(MESSAGE_DAYS))
        val cutoff =
            java.time.LocalDate
                .now()
                .minusDays(STAT_DAYS)
                .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
                .toInt()
        stats.deleteOlderThan(cutoff)
        return true
    }

    private companion object {
        const val EVENT_DAYS = 90L
        const val STAT_DAYS = 30L
        const val MESSAGE_DAYS = 30L
    }
}

@Module
@InstallIn(SingletonComponent::class)
object CleanupModule {
    @Provides
    @IntoSet
    fun cleanup(
        messages: eu.lelaps.core.data.db.SuspiciousMessageDao,
        events: eu.lelaps.core.data.db.EventDao,
        stats: eu.lelaps.core.data.db.DomainStatDao,
        clock: eu.lelaps.core.common.Clock,
    ): DailyUpdater = CleanupUpdater(messages, events, stats, clock)
}
