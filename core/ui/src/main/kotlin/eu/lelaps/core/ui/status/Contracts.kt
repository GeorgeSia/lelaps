package eu.lelaps.core.ui.status

import android.app.Activity
import android.content.Context
import androidx.annotation.StringRes
import eu.lelaps.core.common.RiskLevel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn

/**
 * A protection shown on the home screen (e.g. "Website protection", "Call guard").
 * Features add one via Hilt `@IntoSet`.
 */
interface ProtectionComponent {
    /** Sort order on the home screen. */
    val order: Int

    @get:StringRes val title: Int

    val status: Flow<ComponentStatus>
}

data class ComponentStatus(
    val level: RiskLevel,
    @param:StringRes val text: Int,
    /** Optional fix: opens the right settings page or screen. */
    val fix: ((Activity) -> Unit)? = null,
    @param:StringRes val fixLabel: Int? = null,
)

/**
 * One setup step in onboarding, usually a permission (plan 1.12).
 * Steps show in [order]. A step is skipped when [isDone] is true.
 */
interface SetupStep {
    val id: String
    val order: Int

    @get:StringRes val title: Int

    @get:StringRes val body: Int

    /** Optional extra notice, e.g. the VPN slot warning (plan §6). */
    @get:StringRes val notice: Int? get() = null

    fun isDone(context: Context): Boolean

    /** Starts the system dialog or settings page. */
    fun start(activity: Activity)
}

/** Re-checks a cheap status every few seconds (permissions can change in system settings). */
fun pollingStatus(
    everyMs: Long = 3_000,
    check: () -> ComponentStatus,
): Flow<ComponentStatus> =
    kotlinx.coroutines.flow
        .flow {
            while (true) {
                emit(check())
                kotlinx.coroutines.delay(everyMs)
            }
        }.distinctUntilChangedBy { it.level to it.text }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
