package eu.lelaps.feature.messages

import eu.lelaps.core.data.settings.OpenWarning

/**
 * Phase 30: when to show the red banner. Shown each time the app that got a dangerous message comes to the front,
 * hidden when another app does, gone for good when the user taps OK (the warning is removed) or it ends.
 */
class BannerRule {
    sealed interface Step {
        data object None : Step

        data object Hide : Step

        data class Show(
            val warnings: List<OpenWarning>,
        ) : Step
    }

    private var front: String? = null
    private val shown = mutableSetOf<Long>()
    private var showing = false

    @Synchronized
    fun step(
        foreground: String?,
        warnings: List<OpenWarning>,
        now: Long,
    ): Step {
        var hide = false
        if (foreground != front) {
            front = foreground
            shown.clear()
            hide = showing
            showing = false
        }
        val active = warnings.filter { it.pkg == foreground && it.until > now }
        if (active.any { it.id !in shown }) {
            shown += active.map { it.id }
            showing = true
            return Step.Show(active)
        }
        return if (hide) Step.Hide else Step.None
    }

    /** The user tapped OK. */
    @Synchronized
    fun closed() {
        showing = false
    }
}
