package eu.lelaps.feature.device

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Phase 32: Android 12+ can turn off 2G, the old network that fake mobile antennas use to read calls and SMS.
 * Apps cannot read the "Allow 2G" switch (Android keeps it for system apps), so Lelaps only knows whether the
 * phone has it.
 */
enum class TwoGState { HAS_SWITCH, NO_SWITCH }

enum class TwoGTip { OFF, CHECK, NONE }

object TwoGRules {
    fun tip(
        state: TwoGState,
        advancedProtection: Boolean,
    ): TwoGTip =
        when {
            state == TwoGState.NO_SWITCH -> TwoGTip.NONE
            // Advanced Protection turns 2G off and keeps it off.
            advancedProtection -> TwoGTip.OFF
            else -> TwoGTip.CHECK
        }
}

object TwoGReader {
    fun state(context: Context): TwoGState =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        ) {
            TwoGState.HAS_SWITCH
        } else {
            TwoGState.NO_SWITCH
        }
}
