package eu.lelaps.core.data.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.SettingsRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    /** Shared client for app downloads. No cookies, no cache of user data, short timeouts. */
    @Provides
    @Singleton
    fun okHttp(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

    @Provides
    @Singleton
    fun rules(
        @ApplicationContext context: Context,
        client: OkHttpClient,
        countryDetector: CountryDetector,
        settings: SettingsRepository,
        dispatchers: DispatcherProvider,
        keyTrust: eu.lelaps.core.data.rules.KeyTrust,
    ): RulesProvider = RulesProvider.create(context, client, countryDetector, settings, dispatchers, keyTrust)
}
