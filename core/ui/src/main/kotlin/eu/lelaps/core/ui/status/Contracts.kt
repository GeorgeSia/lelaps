package eu.lelaps.core.ui.status

import android.app.Activity
import android.content.Context
import androidx.annotation.StringRes
import eu.lelaps.core.common.RiskLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * A protection shown on the home screen (e.g. "Website protection", "Call guard").
 * Features add one via Hilt `@IntoSet`.
 */
interface ProtectionComponent {
    /** Sort order on the home screen. */
    val order: Int

    @get:StringRes val title: Int

    val status: Flow<ComponentStatus>

    /** App screen with details and settings for this protection (route name), or null. */
    val route: String? get() = null

    /** False for checks that only matter when something is wrong (e.g. alerts off): no tile, only a Home card. */
    val showInGrid: Boolean get() = true
}

data class ComponentStatus(
    val level: RiskLevel,
    @param:StringRes val text: Int,
    /** Optional fix: opens the right settings page or screen. */
    val fix: ((Activity) -> Unit)? = null,
    @param:StringRes val fixLabel: Int? = null,
    /** Precise items: which app or setting, why, and what to do (v1.1 dashboard). */
    val findings: List<Finding> = emptyList(),
) {
    /** Compares content, not lambdas: used to skip repeated equal statuses. */
    val key: Any get() = Triple(level, text, findings.map { it.id to it.level })
}

/** Text from a resource (with an optional argument) or a plain string such as an app name. */
sealed interface UiText {
    data class Plain(
        val value: String,
    ) : UiText

    data class Res(
        @param:StringRes val id: Int,
        val arg: String? = null,
    ) : UiText
}

/** A button on a finding. Runs on the main thread with the current activity. */
data class FindingAction(
    @param:StringRes val label: Int,
    val run: suspend (Activity) -> Unit,
)

/**
 * One precise thing that needs attention, e.g. "Galaxy Buds Live: can read your notifications".
 * [action] is the one main action (plan §3); [more] holds calm extra choices ("I trust this app").
 */
data class Finding(
    val id: String,
    val level: RiskLevel,
    val title: UiText,
    val reasons: List<UiText> = emptyList(),
    val action: FindingAction? = null,
    val more: List<FindingAction> = emptyList(),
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

/**
 * Asks every [pollingStatus] to check again at once. Lelaps calls it when its screen comes back,
 * e.g. after the user fixed a setting in Android settings (QA H9). Costs one check, no faster polling.
 */
object StatusRefresh {
    private val requests =
        MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val requested: Flow<Unit> = requests.asSharedFlow()

    fun request() {
        requests.tryEmit(Unit)
    }
}

/** Re-checks a cheap status every few seconds (permissions can change in system settings), and on [refresh]. */
fun pollingStatus(
    everyMs: Long = 3_000,
    refresh: Flow<Unit> = StatusRefresh.requested,
    check: () -> ComponentStatus,
): Flow<ComponentStatus> =
    merge(ticks(everyMs), refresh)
        .map { check() }
        .distinctUntilChangedBy { it.key }
        .flowOn(Dispatchers.Default)

private fun ticks(everyMs: Long): Flow<Unit> =
    flow {
        while (true) {
            emit(Unit)
            delay(everyMs)
        }
    }
