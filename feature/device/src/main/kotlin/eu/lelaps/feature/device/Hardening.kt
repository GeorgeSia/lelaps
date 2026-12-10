package eu.lelaps.feature.device

import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import eu.lelaps.core.common.Log

/** Phase 27.3: Android's Advanced Protection or Samsung Auto Blocker, for people at higher risk. */
enum class HardeningTip { AP_ON, AP_OFF, AUTO_BLOCKER, NONE }

object HardeningRules {
    fun tip(
        available: Boolean,
        on: Boolean,
        samsung: Boolean,
    ): HardeningTip =
        when {
            available && on -> HardeningTip.AP_ON
            samsung -> HardeningTip.AUTO_BLOCKER
            available -> HardeningTip.AP_OFF
            else -> HardeningTip.NONE
        }
}

object HardeningReader {
    private const val TAG = "Hardening"

    fun tip(context: Context): HardeningTip {
        val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return HardeningRules.tip(false, false, samsung)
        val manager = context.getSystemService(AdvancedProtectionManager::class.java)
        val on =
            try {
                manager?.isAdvancedProtectionEnabled
            } catch (e: SecurityException) {
                Log.w(TAG, "advanced protection not readable: ${e.javaClass.simpleName}")
                null
            }
        return HardeningRules.tip(on != null, on == true, samsung)
    }
}
