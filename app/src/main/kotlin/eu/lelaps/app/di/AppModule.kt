package eu.lelaps.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import eu.lelaps.app.AppStartup
import eu.lelaps.app.BuildConfig
import eu.lelaps.core.data.community.CommunityConfig
import eu.lelaps.core.data.rules.KeyTrust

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

    /** The dev signing key is trusted only in debug builds and local-server test builds, never in a Play build. */
    @Provides
    fun keyTrust(): KeyTrust = KeyTrust(allowDevKey = BuildConfig.DEBUG || BuildConfig.COMMUNITY_LOCAL_TEST)
}
