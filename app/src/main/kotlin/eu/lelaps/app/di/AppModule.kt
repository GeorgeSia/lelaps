package eu.lelaps.app.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import eu.lelaps.app.AppStartup

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {
    /** Allows an empty set when no feature adds a startup hook. */
    @Multibinds
    fun startups(): Set<AppStartup>
}
