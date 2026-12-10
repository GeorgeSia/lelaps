package eu.lelaps.feature.dns.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.apps.AppAccessReader
import eu.lelaps.core.data.db.DomainStat
import eu.lelaps.core.data.db.DomainStatDao
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.CustomList
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.lists.Domains
import eu.lelaps.core.rules.TrackerCatalog
import eu.lelaps.feature.dns.engine.DnsAddress
import eu.lelaps.feature.dns.engine.DnsMessage
import eu.lelaps.feature.dns.engine.DohResolver
import eu.lelaps.feature.dns.engine.DotResolver
import eu.lelaps.feature.dns.engine.PlainResolver
import eu.lelaps.feature.dns.report.AppReport
import eu.lelaps.feature.dns.report.PrivacyReportRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

/** Launcher apps only: what the user knows. Needs no QUERY_ALL_PACKAGES. */
internal fun launcherApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val found =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    return found
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName }
        .map { AppInfo(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }
        .sortedBy { it.label.lowercase() }
}

/**
 * Apps the user changed (no internet, trackers allowed) that have no home-screen icon, e.g. a keyboard blocked
 * from the Home keyboard warning. They are listed too, so the change can be undone.
 */
internal fun extraPackages(
    launcher: Set<String>,
    changed: Set<String>,
): Set<String> = changed - launcher

private fun installedApp(
    context: Context,
    pkg: String,
): AppInfo? =
    try {
        val pm = context.packageManager

        @Suppress("DEPRECATION")
        val info = pm.getApplicationInfo(pkg, 0)
        AppInfo(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

internal fun appLabel(
    context: Context,
    pkg: String,
): String =
    try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }

@HiltViewModel
class AppControlViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val dispatchers: DispatcherProvider,
    ) : ViewModel() {
        private val apps = MutableStateFlow<List<AppInfo>?>(null)
        val appList: StateFlow<List<AppInfo>?> = apps.asStateFlow()
        val state: StateFlow<AppSettings> =
            settings.settings.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                AppSettings(),
            )

        init {
            viewModelScope.launch {
                val s = settings.current()
                apps.value =
                    withContext(dispatchers.io) {
                        val launcher = launcherApps(context)
                        val extra =
                            extraPackages(
                                launcher.map { it.packageName }.toSet(),
                                s.appsWithoutInternet + s.appsTrackersAllowed,
                            ).mapNotNull { installedApp(context, it) }
                        (launcher + extra).sortedBy { it.label.lowercase() }
                    }
            }
        }

        fun setInternet(
            pkg: String,
            allowed: Boolean,
        ) = viewModelScope.launch {
            settings.update {
                it.copy(
                    appsWithoutInternet =
                        if (allowed) {
                            it.appsWithoutInternet - pkg
                        } else {
                            it.appsWithoutInternet +
                                pkg
                        },
                )
            }
        }

        fun setTrackersBlocked(
            pkg: String,
            blocked: Boolean,
        ) = viewModelScope.launch {
            settings.update {
                it.copy(
                    appsTrackersAllowed =
                        if (blocked) {
                            it.appsTrackersAllowed - pkg
                        } else {
                            it.appsTrackersAllowed +
                                pkg
                        },
                )
            }
        }
    }

/** F3 privacy report, last 7 days, with tracker company details (v1.2). */
@HiltViewModel
class PrivacyReportViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        stats: DomainStatDao,
        private val rules: RulesProvider,
        private val dispatchers: DispatcherProvider,
    ) : ViewModel() {
        private val weekAgo = LocalDate.now().minusDays(6).format(DateTimeFormatter.BASIC_ISO_DATE).toInt()
        private val access = AppAccessReader(context)

        val reports: StateFlow<List<AppReport>?> =
            stats
                .since(weekAgo)
                .map { rows -> withContext(dispatchers.io) { group(rows, rules.trackers()) } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        private fun group(
            rows: List<DomainStat>,
            catalog: TrackerCatalog,
        ): List<AppReport> =
            rows
                .groupBy { it.packageName }
                .map { (pkg, list) ->
                    PrivacyReportRules.build(
                        packageName = pkg,
                        label = appLabel(context, pkg),
                        rows = list,
                        catalog = catalog,
                        access = access.accessOf(pkg),
                        androidPart = access.isAndroidPart(pkg),
                    )
                }.filter { it.trackerHits + it.blockedThreats > 0 }
                .sortedWith(
                    compareByDescending<AppReport> { it.level.ordinal }
                        .thenByDescending { it.trackerHits + it.blockedThreats * THREAT_WEIGHT },
                )

        private companion object {
            const val THREAT_WEIGHT = 100
        }
    }

sealed interface TestResult {
    data object Running : TestResult

    data object Ok : TestResult

    data object Failed : TestResult
}

@HiltViewModel
class AdvancedDnsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val lists: ListStore,
        private val client: OkHttpClient,
        stats: DomainStatDao,
    ) : ViewModel() {
        val state: StateFlow<AppSettings> =
            settings.settings.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                AppSettings(),
            )
        val snapshot = lists.snapshot
        private val test = MutableStateFlow<TestResult?>(null)
        val testResult: StateFlow<TestResult?> = test.asStateFlow()
        private val updating = MutableStateFlow(false)
        val isUpdating: StateFlow<Boolean> = updating.asStateFlow()

        val recentBlocked: StateFlow<List<eu.lelaps.feature.dns.report.BlockedAddress>> =
            stats
                .since(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE).toInt())
                .map { rows -> eu.lelaps.feature.dns.report.BlockedToday.merge(rows, RECENT) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        /** Returns false (and saves nothing) if the address is not valid. */
        fun setServer(server: DnsServer): Boolean {
            val ok =
                server == DnsServer.QUAD9 ||
                    when (server.kind) {
                        DnsServer.Kind.DOH -> DnsAddress.validDoh(server.address)
                        DnsServer.Kind.DOT -> DnsAddress.validDot(server.address)
                        DnsServer.Kind.PLAIN -> DnsAddress.validPlain(server.address)
                    }
            if (ok) {
                viewModelScope.launch {
                    settings.update { it.copy(dnsServer = server.copy(address = server.address.trim())) }
                }
            }
            return ok
        }

        fun testServer(server: DnsServer) =
            viewModelScope.launch {
                test.value = TestResult.Running
                val resolver =
                    try {
                        when (server.kind) {
                            DnsServer.Kind.DOH -> DohResolver(client, server.address)
                            DnsServer.Kind.DOT -> DotResolver(server.address)
                            DnsServer.Kind.PLAIN ->
                                if (DnsAddress.validPlain(
                                        server.address,
                                    )
                                ) {
                                    PlainResolver(InetAddress.getByName(server.address))
                                } else {
                                    null
                                }
                        }
                    } catch (_: UnknownHostException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                val ok =
                    resolver?.resolve(DnsMessage.buildQuery(TEST_ID, "example.com", DnsMessage.TYPE_A))?.let {
                        it is Outcome.Success && DnsMessage.rcode(it.value) == DnsMessage.RCODE_NOERROR
                    } ?: false
                test.value = if (ok) TestResult.Ok else TestResult.Failed
            }

        fun addList(url: String): Boolean {
            val clean = url.trim()
            if (!clean.startsWith("https://")) return false
            viewModelScope.launch {
                settings.update { s ->
                    if (s.customLists.any { it.url == clean }) {
                        s
                    } else {
                        s.copy(
                            customLists =
                                s.customLists + CustomList(clean),
                        )
                    }
                }
                refreshCustom()
            }
            return true
        }

        fun toggleList(
            url: String,
            enabled: Boolean,
        ) = viewModelScope.launch {
            settings.update { s ->
                s.copy(
                    customLists =
                        s.customLists.map {
                            if (it.url ==
                                url
                            ) {
                                it.copy(enabled = enabled)
                            } else {
                                it
                            }
                        },
                )
            }
            refreshCustom()
        }

        fun removeList(url: String) =
            viewModelScope.launch {
                settings.update { s -> s.copy(customLists = s.customLists.filterNot { it.url == url }) }
                refreshCustom()
            }

        fun refreshCustom() =
            viewModelScope.launch {
                updating.value = true
                lists.updateCustom()
                lists.load()
                updating.value = false
            }

        /** Returns false if the text is not a valid domain. */
        fun addOwn(
            domain: String,
            block: Boolean,
        ): Boolean {
            val d =
                Domains.normalize(domain.removePrefix("https://").removePrefix("http://").substringBefore('/'))
                    ?: return false
            viewModelScope.launch {
                settings.update {
                    if (block) {
                        it.copy(
                            ownBlockedDomains = it.ownBlockedDomains + d,
                            ownAllowedDomains =
                                it.ownAllowedDomains - d,
                        )
                    } else {
                        it.copy(
                            ownAllowedDomains = it.ownAllowedDomains + d,
                            ownBlockedDomains =
                                it.ownBlockedDomains - d,
                        )
                    }
                }
            }
            return true
        }

        fun removeOwn(domain: String) =
            viewModelScope.launch {
                settings.update {
                    it.copy(
                        ownBlockedDomains = it.ownBlockedDomains - domain,
                        ownAllowedDomains =
                            it.ownAllowedDomains - domain,
                    )
                }
            }

        fun setBlockTrackers(on: Boolean) = viewModelScope.launch { settings.update { it.copy(blockTrackers = on) } }

        fun setWebProtection(on: Boolean) = viewModelScope.launch { settings.update { it.copy(webProtection = on) } }

        private companion object {
            const val TEST_ID = 4711
            const val RECENT = 30
        }
    }
