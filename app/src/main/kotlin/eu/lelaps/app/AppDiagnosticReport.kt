package eu.lelaps.app

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.ReportText
import eu.lelaps.core.data.diagnostics.DiagnosticNotes
import eu.lelaps.core.data.diagnostics.DiagnosticReport
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.DiagnosticSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.SetupStep
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 31: the diagnostic report the user can add to feedback. In English (it is read by the developer), built only
 * from: versions, each protection's own status line, which setup steps are done, [DiagnosticSettings] (on/off and
 * counts) and Lelaps' scrubbed technical notes. No messages, numbers, contacts, names, sites or app names.
 */
@Singleton
class AppDiagnosticReport
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val rules: RulesProvider,
        private val lists: ListStore,
        private val components: Set<@JvmSuppressWildcards ProtectionComponent>,
        private val setupSteps: Set<@JvmSuppressWildcards SetupStep>,
        private val notes: DiagnosticNotes,
        private val dispatchers: DispatcherProvider,
    ) : DiagnosticReport {
        override suspend fun build(): String =
            withContext(dispatchers.default) {
                val now = System.currentTimeMillis()
                val english =
                    context.createConfigurationContext(
                        Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) },
                    )
                val r = rules.rules.value
                val l = lists.snapshot.value
                val head = mutableListOf<String>()
                head += "Lelaps diagnostic report"
                head += "created: " + SimpleDateFormat("yyyy-MM-dd HH:mm (z)", Locale.ROOT).format(Date(now))
                head +=
                    "app: Lelaps ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, " +
                    (if (BuildConfig.DEBUG) "debug" else "release") + ")"
                head +=
                    "phone: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
                    "${Build.MANUFACTURER} ${Build.MODEL}"
                head +=
                    "packs: country ${r?.country ?: "?"} ${r?.region?.version ?: "none"}, " +
                    "worldwide ${r?.global?.version ?: "none"}"
                head +=
                    "lists: threats v${l.threatsVersion} (${l.threatsCount} sites), " +
                    "extra list sites ${l.customCount}, " +
                    "message model ${l.textModel?.version?.let { "v$it" } ?: "none"}"
                head += ""
                head += "Protections:"
                components.sortedBy { it.order }.forEach { c ->
                    val status = withTimeoutOrNull(STATUS_WAIT_MS) { c.status.first() }
                    head +=
                        "- " + english.getString(c.title) + ": " +
                        if (status == null) {
                            "no answer"
                        } else {
                            "${status.level}, \"${english.getString(status.text)}\"" +
                                status.findings.takeIf { it.isNotEmpty() }?.let { f ->
                                    ", things to check: " +
                                        f.groupingBy {
                                            it.level
                                        }.eachCount().entries.joinToString { "${it.value} ${it.key}" }
                                }.orEmpty()
                        }
                }
                head += ""
                head += "Setup steps:"
                setupSteps.sortedBy { it.order }.forEach { s ->
                    head += "- ${s.id}: " + if (s.isDone(context)) "done" else "not done"
                }
                head += ""
                head += "Settings:"
                DiagnosticSettings.lines(settings.current(), now).forEach { head += "- $it" }
                val clock = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT)
                ReportText.build(head, notes.recent()) { clock.format(Date(it)) }
            }

        override fun clearNotes() = notes.clear()

        private companion object {
            const val STATUS_WAIT_MS = 2_000L
        }
    }

@Module
@InstallIn(SingletonComponent::class)
interface DiagnosticsModule {
    @Binds
    fun report(impl: AppDiagnosticReport): DiagnosticReport
}
