package eu.lelaps.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.lelaps.app.AppStartup
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.feature.device.AppScanWorker
import eu.lelaps.feature.device.DeviceStartup
import eu.lelaps.feature.dns.service.DnsController
import eu.lelaps.feature.help.WeeklyScoreWorker
import eu.lelaps.feature.wifi.WifiGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Startup hooks of features. */
@Module
@InstallIn(SingletonComponent::class)
object FeatureStartupModule {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @IntoSet
    fun lists(store: ListStore): AppStartup = AppStartup { scope.launch { store.load() } }

    /** Phase 32: new spyware or stalkerware app lists → check the apps already on the phone again. */
    @Provides
    @IntoSet
    fun appListsChanged(store: ListStore): AppStartup =
        AppStartup { app ->
            scope.launch {
                store.snapshot
                    .map { it.appListsVersion }
                    .filter { it != 0L }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { AppScanWorker.runNow(app) }
            }
        }

    @Provides
    @IntoSet
    fun dns(controller: DnsController): AppStartup = AppStartup { controller.attach(it) }

    @Provides
    @IntoSet
    fun wifi(guard: WifiGuard): AppStartup = AppStartup { guard.attach(it) }

    @Provides
    @IntoSet
    fun device(startup: DeviceStartup): AppStartup = AppStartup { startup.attach(it) }

    @Provides
    @IntoSet
    fun weeklyScore(): AppStartup = AppStartup { WeeklyScoreWorker.schedule(it) }
}
