package eu.lelaps.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.DefaultDispatcherProvider
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.db.LelapsDatabase
import eu.lelaps.core.data.settings.DataStoreSettingsRepository
import eu.lelaps.core.data.settings.SettingsRepository
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun settings(
        @ApplicationContext context: Context,
    ): SettingsRepository = DataStoreSettingsRepository(context.settingsStore)

    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): LelapsDatabase = Room.databaseBuilder(context, LelapsDatabase::class.java, LelapsDatabase.NAME).build()

    @Provides fun events(db: LelapsDatabase) = db.events()

    @Provides fun reportedNumbers(db: LelapsDatabase) = db.reportedNumbers()

    @Provides fun domainStats(db: LelapsDatabase) = db.domainStats()

    @Provides fun suspiciousMessages(db: LelapsDatabase) = db.suspiciousMessages()

    @Provides fun communityReports(db: LelapsDatabase) = db.communityReports()

    @Provides
    @Singleton
    fun countryDetector(
        @ApplicationContext context: Context,
    ): CountryDetector = CountryDetector.from(context)

    @Provides fun dispatchers(): DispatcherProvider = DefaultDispatcherProvider

    @Provides fun clock(): Clock = Clock.SYSTEM
}
