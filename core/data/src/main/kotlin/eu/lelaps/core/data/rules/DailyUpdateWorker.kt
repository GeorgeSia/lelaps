package eu.lelaps.core.data.rules

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import eu.lelaps.core.common.Log
import java.util.concurrent.TimeUnit

/**
 * Something that refreshes downloaded data once a day (packs, blocklists, malware hashes).
 * Features add their own via Hilt multibinding.
 */
interface DailyUpdater {
    val name: String

    /** Returns false on a temporary failure (the worker retries later). */
    suspend fun update(): Boolean
}

@HiltWorker
class DailyUpdateWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val updaters: Set<@JvmSuppressWildcards DailyUpdater>,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            var allOk = true
            updaters.forEach { updater ->
                val ok =
                    try {
                        updater.update()
                    } catch (
                        @Suppress("TooGenericExceptionCaught") e: Exception,
                    ) {
                        Log.w(TAG, "${updater.name} failed", e)
                        false
                    }
                if (!ok) allOk = false
            }
            return if (allOk || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
        }

        companion object {
            private const val TAG = "DailyUpdate"
            private const val MAX_RETRIES = 3
            private const val WORK_NAME = "daily-update"
            private const val NOW_NAME = "daily-update-now"

            fun schedule(context: Context) {
                val request =
                    PeriodicWorkRequestBuilder<DailyUpdateWorker>(1, TimeUnit.DAYS)
                        .setConstraints(
                            Constraints
                                .Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .setRequiresBatteryNotLow(true)
                                .build(),
                        ).build()
                WorkManager
                    .getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }

            /** "Update now" (security check L2): one run as soon as there is a network; taps while it waits add nothing. */
            fun runNow(context: Context) {
                val request =
                    OneTimeWorkRequestBuilder<DailyUpdateWorker>()
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build()
                WorkManager.getInstance(context).enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.KEEP, request)
            }
        }
    }

/** Daily pack refresh. */
class PackUpdater(
    private val rules: RulesProvider,
) : DailyUpdater {
    override val name = "packs"

    override suspend fun update(): Boolean {
        rules.refresh()
        return true
    }
}
