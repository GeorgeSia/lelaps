package eu.lelaps.feature.device

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.status.SetupStep

/** Phone makers whose battery saving stops background apps (plan §9 risk "vendors kill background service"). */
enum class PhoneMaker { SAMSUNG, XIAOMI, HUAWEI, OPPO, VIVO, OTHER }

/** Pure rules, testable without Android. */
object BatteryRules {
    fun maker(
        manufacturer: String?,
        brand: String?,
    ): PhoneMaker {
        val names = listOfNotNull(manufacturer, brand).map { it.lowercase() }

        fun any(vararg keys: String) = names.any { n -> keys.any { n.contains(it) } }
        return when {
            any("samsung") -> PhoneMaker.SAMSUNG
            any("xiaomi", "redmi", "poco") -> PhoneMaker.XIAOMI
            any("huawei", "honor") -> PhoneMaker.HUAWEI
            any("oppo", "realme", "oneplus") -> PhoneMaker.OPPO
            any("vivo", "iqoo") -> PhoneMaker.VIVO
            else -> PhoneMaker.OTHER
        }
    }

    /** Stock Android (Pixel, Motorola, Nokia, …) keeps Lelaps running; these makers often stop it. */
    fun strict(maker: PhoneMaker): Boolean = maker != PhoneMaker.OTHER

    fun level(
        exempt: Boolean,
        maker: PhoneMaker,
    ): RiskLevel = if (!exempt && strict(maker)) RiskLevel.CAUTION else RiskLevel.SAFE
}

/** Android side: is Lelaps let run, what to tell the user, where to send them. */
object BatteryGuide {
    val maker: PhoneMaker by lazy { BatteryRules.maker(Build.MANUFACTURER, Build.BRAND) }

    fun exempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** The app's own settings page; the battery choice is one tap from there on every phone maker. */
    fun fixIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    @StringRes
    fun steps(maker: PhoneMaker): Int =
        when (maker) {
            PhoneMaker.SAMSUNG -> R.string.battery_steps_samsung
            PhoneMaker.XIAOMI -> R.string.battery_steps_xiaomi
            PhoneMaker.HUAWEI -> R.string.battery_steps_huawei
            PhoneMaker.OPPO -> R.string.battery_steps_oppo
            PhoneMaker.VIVO -> R.string.battery_steps_vivo
            PhoneMaker.OTHER -> R.string.battery_steps_other
        }

    fun healthItem(context: Context): HealthItem {
        val level = BatteryRules.level(exempt(context), maker)
        return HealthItem(
            id = "battery",
            level = level,
            title = R.string.health_battery_title,
            text = if (level == RiskLevel.SAFE) R.string.health_battery_ok else steps(maker),
            fix = fixIntent(context),
        )
    }
}

/** Setup step on phones that stop background apps. Done when Lelaps may run, or on stock Android. */
class BatteryStep : SetupStep {
    override val id = "battery"
    override val order = 45
    override val title = R.string.step_battery_title
    override val body = BatteryGuide.steps(BatteryGuide.maker)

    override fun isDone(context: Context) = !BatteryRules.strict(BatteryGuide.maker) || BatteryGuide.exempt(context)

    override fun start(activity: Activity) {
        activity.startActivity(BatteryGuide.fixIntent(activity))
    }
}
