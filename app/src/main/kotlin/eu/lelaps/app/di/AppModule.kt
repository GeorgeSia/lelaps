package eu.lelaps.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import eu.lelaps.app.AppStartup
import eu.lelaps.app.BuildConfig
import eu.lelaps.core.data.community.CommunityConfig

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    /** Allows an empty set when no feature adds a startup hook. */
    @Multibinds
    fun startups(): Set<AppStartup>
}

@Module
@InstallIn(SingletonComponent::class)
object CommunityConfigModule {
    /** Phase 19a: server address and Play Integrity project come from the build (see app/build.gradle.kts). */
    @Provides
    fun communityConfig(): CommunityConfig =
        CommunityConfig(BuildConfig.COMMUNITY_URL, BuildConfig.PLAY_CLOUD_PROJECT, BuildConfig.COMMUNITY_LOCAL_TEST)
}
