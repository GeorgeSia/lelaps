package eu.lelaps.feature.device

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.data.settings.TrustedApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** One place that runs the app audit with the user's trusted apps and the pack's maker stores. */
@Singleton
class AppChecker
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val rules: RulesProvider,
        private val dispatchers: DispatcherProvider,
        private val lists: ListStore,
    ) {
        /** Emits when the user's trusted apps change. */
        val trustChanges: Flow<List<TrustedApp>> = settings.settings.map { it.trustedApps }.distinctUntilChanged()

        suspend fun audit(): List<AuditedApp> =
            withContext(dispatchers.io) {
                val global = rules.rules.value?.global
                val stores = global?.makerStores?.takeIf { it.isNotEmpty() }?.toSet() ?: MakerTrust.DEFAULT_MAKER_STORES
                val prefixes =
                    global?.makerPrefixes?.takeIf { it.isNotEmpty() }?.toSet() ?: MakerTrust.DEFAULT_MAKER_PREFIXES
                // A scan in a fresh process can come before the lists are loaded (Phase 32).
                val snap = lists.snapshot.value.takeIf { it.appListsVersion != 0L } ?: lists.load()
                AppAudit(
                    context,
                    { malwareList(context) },
                    settings.current().trustedApps,
                    stores,
                    prefixes,
                    snap.spywareApps,
                    snap.stalkerwareApps,
                ).audit()
            }

        /** "I trust this app". Bound to the app's signing key, so a different app with the same name is not trusted. */
        suspend fun trust(
            packageName: String,
            signer: String?,
        ) {
            if (signer == null) return
            settings.update { s ->
                s.copy(
                    trustedApps =
                        s.trustedApps.filterNot { it.packageName == packageName } + TrustedApp(packageName, signer),
                )
            }
        }

        suspend fun untrust(packageName: String) {
            settings.update { s -> s.copy(trustedApps = s.trustedApps.filterNot { it.packageName == packageName }) }
        }
    }
