package eu.lelaps.feature.help

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import eu.lelaps.core.alerts.Alert
import eu.lelaps.core.alerts.AlertChannel
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.ProtectionComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** plan F28: one number plus the top 1–2 fixes. */
data class SecurityScore(
    val score: Int,
    val fixes: List<Pair<ProtectionComponent, ComponentStatus>>,
)

object ScoreRules {
    private const val CAUTION_COST = 10
    private const val DANGER_COST = 25
    private const val TOP_FIXES = 2

    fun compute(items: List<Pair<ProtectionComponent, ComponentStatus>>): SecurityScore {
        val cost =
            items.sumOf { (_, s) ->
                when (s.level) {
                    RiskLevel.SAFE -> 0
                    RiskLevel.CAUTION -> CAUTION_COST
                    RiskLevel.DANGER -> DANGER_COST
                }
            }
        val fixes =
            items
                .filter { it.second.level != RiskLevel.SAFE }
                .sortedWith(
                    compareByDescending<Pair<ProtectionComponent, ComponentStatus>> {
                        it.second.level.ordinal
                    }.thenBy { it.first.order },
                )
                .take(TOP_FIXES)
        return SecurityScore((100 - cost).coerceIn(0, 100), fixes)
    }

    /** 90+ good, 60+ needs a look, below 60 needs action. */
    fun level(score: Int): RiskLevel =
        when {
            score >= GOOD_SCORE -> RiskLevel.SAFE
            score >= OK_SCORE -> RiskLevel.CAUTION
            else -> RiskLevel.DANGER
        }

    private const val GOOD_SCORE = 90
    private const val OK_SCORE = 60

    suspend fun current(components: Set<ProtectionComponent>): SecurityScore =
        compute(
            components.sortedBy { it.order }.mapNotNull { c ->
                withTimeoutOrNull(STATUS_TIMEOUT_MS) { c.status.first() }?.let { c to it }
            },
        )

    private const val STATUS_TIMEOUT_MS = 5_000L
}

@HiltWorker
class WeeklyScoreWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val components: Set<@JvmSuppressWildcards ProtectionComponent>,
        private val notifier: AlertNotifier,
        private val settings: SettingsRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!settings.current().weeklyScore) return Result.success()
            val score = ScoreRules.current(components)
            val ctx = applicationContext
            val fix = score.fixes.firstOrNull()?.let { ctx.getString(it.first.title) }
            notifier.show(
                Alert(
                    key = "weekly-score",
                    level = if (score.score >= GOOD) RiskLevel.SAFE else RiskLevel.CAUTION,
                    title = ctx.getString(R.string.score_notice_title, score.score),
                    text =
                        if (fix ==
                            null
                        ) {
                            ctx.getString(R.string.score_notice_all_good)
                        } else {
                            ctx.getString(R.string.score_notice_fix, fix)
                        },
                    channel = AlertChannel.INFO,
                ),
            )
            return Result.success()
        }

        companion object {
            private const val GOOD = 90

            fun schedule(context: Context) {
                WorkManager
                    .getInstance(context)
                    .enqueueUniquePeriodicWork(
                        "weekly-score",
                        ExistingPeriodicWorkPolicy.KEEP,
                        PeriodicWorkRequestBuilder<WeeklyScoreWorker>(
                            7,
                            TimeUnit.DAYS,
                        ).setInitialDelay(7, TimeUnit.DAYS).build(),
                    )
            }
        }
    }
