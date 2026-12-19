package eu.lelaps.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.diagnostics.DiagnosticNotes
import eu.lelaps.core.data.rules.DailyUpdateWorker
import eu.lelaps.core.data.rules.RulesProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class LelapsApp :
    Application(),
    Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var rules: RulesProvider

    @Inject lateinit var startup: Set<@JvmSuppressWildcards AppStartup>

    @Inject lateinit var notes: DiagnosticNotes

    val appScope = CoroutineScope(SupervisorJob())

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Debug: all levels. Release: warnings and errors only. Log text never holds user data (see Redact).
        run {
            Log.sink =
                Log.Sink { level, tag, message, error ->
                    // Phase 31: Lelaps' own notes for an optional diagnostic report (scrubbed, 3 days, on the phone).
                    notes.record(level, tag, message, error)
                    if (!BuildConfig.DEBUG && level != Log.Level.WARN && level != Log.Level.ERROR) return@Sink
                    val t = "Lelaps/$tag"
                    when (level) {
                        Log.Level.DEBUG -> android.util.Log.d(t, message, error)
                        Log.Level.INFO -> android.util.Log.i(t, message, error)
                        Log.Level.WARN -> android.util.Log.w(t, message, error)
                        Log.Level.ERROR -> android.util.Log.e(t, message, error)
                    }
                }
        }
        appScope.launch { rules.load() }
        rules.followCountry(appScope)
        DailyUpdateWorker.schedule(this)
        startup.forEach { it.onStart(this) }
    }
}

/** Features that must start something at app start (monitors, workers). */
fun interface AppStartup {
    fun onStart(app: Application)
}
