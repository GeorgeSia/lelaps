package eu.lelaps.feature.device

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import eu.lelaps.core.common.RiskLevel
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/** One phone health check (plan F17). */
data class HealthItem(
    val id: String,
    val level: RiskLevel,
    @param:StringRes val title: Int,
    @param:StringRes val text: Int,
    /** Settings page that fixes it, or null (guide text only). */
    val fix: Intent? = null,
    val textArg: String? = null,
    /** Phase 27.3: label of the button on a tip (a 🟢 row that still offers a step). Tips are never Home findings. */
    @param:StringRes val tipAction: Int? = null,
)

/** Pure rules, testable without Android. */
object HealthRules {
    /** Patch level age: < 6 months safe, < 1 year caution, older danger. */
    fun patchLevel(
        patch: String?,
        today: LocalDate,
    ): RiskLevel {
        val date =
            try {
                LocalDate.parse(patch ?: return RiskLevel.CAUTION)
            } catch (_: DateTimeParseException) {
                return RiskLevel.CAUTION
            }
        val days = ChronoUnit.DAYS.between(date, today)
        return when {
            days <= SIX_MONTHS -> RiskLevel.SAFE
            days <= ONE_YEAR -> RiskLevel.CAUTION
            else -> RiskLevel.DANGER
        }
    }

    /** Whole months since the security update, or null if the date is missing, bad or in the future. */
    fun patchMonths(
        patch: String?,
        today: LocalDate,
    ): Int? {
        val date =
            try {
                LocalDate.parse(patch ?: return null)
            } catch (_: DateTimeParseException) {
                return null
            }
        if (date.isAfter(today)) return null
        return ChronoUnit.MONTHS.between(date, today).toInt()
    }

    /** Typical signs of a rooted phone. */
    fun rootSigns(
        tags: String?,
        existing: (String) -> Boolean,
    ): Boolean {
        if (tags?.contains("test-keys") == true) return true
        return SU_PATHS.any(existing)
    }

    private const val SIX_MONTHS = 183L
    private const val ONE_YEAR = 366L
    val SU_PATHS =
        listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/su",
            "/data/local/su",
            "/data/local/bin/su",
            "/data/local/xbin/su",
            "/system/app/Superuser.apk",
            "/system/bin/.ext/su",
            "/su/bin/su",
            "/data/adb/magisk",
        )
}

class HealthChecker(
    private val context: Context,
) {
    fun run(): List<HealthItem> {
        val items = mutableListOf<HealthItem>()
        val patch = Build.VERSION.SECURITY_PATCH
        val today = LocalDate.now()
        val patchLevel = HealthRules.patchLevel(patch, today)
        // Phase 32: show how old it is ("2026-08-05, 4 months ago"), and open the update screen where the phone has one.
        val months = HealthRules.patchMonths(patch, today)
        val age =
            months?.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.health_patch_age, it, it) }
        items +=
            HealthItem(
                "patch",
                patchLevel,
                R.string.health_patch_title,
                if (patchLevel == RiskLevel.SAFE) R.string.health_patch_ok else R.string.health_patch_old,
                updateSettings(),
                textArg = listOfNotNull(patch, age).joinToString(", "),
            )
        val secure = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
        items +=
            HealthItem(
                "lock",
                if (secure) RiskLevel.SAFE else RiskLevel.DANGER,
                R.string.health_lock_title,
                if (secure) R.string.health_lock_ok else R.string.health_lock_off,
                Intent(Settings.ACTION_SECURITY_SETTINGS),
            )
        val adb = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        items +=
            HealthItem(
                "usb",
                if (adb) RiskLevel.CAUTION else RiskLevel.SAFE,
                R.string.health_usb_title,
                if (adb) R.string.health_usb_on else R.string.health_usb_ok,
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            )
        val rooted = HealthRules.rootSigns(Build.TAGS) { File(it).exists() }
        items +=
            HealthItem(
                "root",
                if (rooted) RiskLevel.DANGER else RiskLevel.SAFE,
                R.string.health_root_title,
                if (rooted) R.string.health_root_yes else R.string.health_root_ok,
            )
        items += systemItem(SystemAttestation.state())
        items += trafficItems(TrafficReader(context))
        val hardening = HardeningReader.tip(context)
        items += hardeningItem(hardening)
        items += twoGItem(TwoGRules.tip(TwoGReader.state(context), hardening == HardeningTip.AP_ON))
        val installers = AppAudit(context).appsWithInstallPermission()
        items +=
            HealthItem(
                "unknown_sources",
                if (installers.isEmpty()) RiskLevel.SAFE else RiskLevel.CAUTION,
                R.string.health_sources_title,
                if (installers.isEmpty()) R.string.health_sources_ok else R.string.health_sources_on,
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
                textArg = installers.joinToString(", "),
            )
        items += BatteryGuide.healthItem(context)
        items +=
            HealthItem(
                "play_protect",
                RiskLevel.SAFE,
                R.string.health_protect_title,
                R.string.health_protect_text,
                Intent().setClassName(
                    "com.google.android.gms",
                    "com.google.android.gms.security.settings.VerifyAppsSettingsActivity",
                ),
            )
        return items
    }

    /** Phase 27.2: added certificates (always shown), wireless debugging and proxies (only when on). */
    private fun trafficItems(traffic: TrafficReader): List<HealthItem> {
        val out = mutableListOf<HealthItem>()
        val certs = traffic.userCertificates()
        out +=
            HealthItem(
                "certs",
                if (certs.isEmpty()) RiskLevel.SAFE else RiskLevel.CAUTION,
                R.string.health_certs_title,
                if (certs.isEmpty()) R.string.health_certs_ok else R.string.health_certs_added,
                Intent(Settings.ACTION_SECURITY_SETTINGS),
                textArg = certs.joinToString(", ").takeIf { certs.isNotEmpty() },
            )
        if (traffic.wirelessDebugging()) {
            out +=
                HealthItem(
                    "wifi_debug",
                    RiskLevel.CAUTION,
                    R.string.health_wifi_debug_title,
                    R.string.health_wifi_debug_on,
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                )
        }
        val proxies = traffic.proxies()
        if (proxies.isNotEmpty()) {
            out +=
                HealthItem(
                    "proxy",
                    RiskLevel.CAUTION,
                    R.string.health_proxy_title,
                    R.string.health_proxy_on,
                    Intent(Settings.ACTION_WIFI_SETTINGS),
                    textArg = proxies.joinToString(", "),
                )
        }
        return out
    }

    /** The phone's own update screen; the phone details where there is none. */
    private fun updateSettings(): Intent {
        val update = Intent(ACTION_SYSTEM_UPDATE)
        return if (update.resolveActivity(context.packageManager) !=
            null
        ) {
            update
        } else {
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
        }
    }

    /** Phase 32: 2G off, or a tip (never a Home finding) for people at higher risk to turn it off. */
    private fun twoGItem(tip: TwoGTip): List<HealthItem> {
        val text =
            when (tip) {
                TwoGTip.OFF -> R.string.health_2g_off
                TwoGTip.CHECK -> R.string.health_2g_check
                TwoGTip.NONE -> return emptyList()
            }
        return listOf(
            HealthItem(
                "two_g",
                RiskLevel.SAFE,
                R.string.health_2g_title,
                text,
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                tipAction = R.string.health_tip_open.takeIf { tip != TwoGTip.OFF },
            ),
        )
    }

    private companion object {
        /** Settings.ACTION_SYSTEM_UPDATE_SETTINGS (hidden constant; most phones answer it). */
        const val ACTION_SYSTEM_UPDATE = "android.settings.SYSTEM_UPDATE_SETTINGS"
    }

    /** Phase 27.3: Advanced Protection on, or a tip to turn it (or Samsung Auto Blocker) on. */
    private fun hardeningItem(tip: HardeningTip): List<HealthItem> {
        val text =
            when (tip) {
                HardeningTip.AP_ON -> R.string.health_ap_on
                HardeningTip.AP_OFF -> R.string.health_ap_off
                HardeningTip.AUTO_BLOCKER -> R.string.health_auto_blocker
                HardeningTip.NONE -> return emptyList()
            }
        val action = R.string.health_tip_open.takeIf { tip != HardeningTip.AP_ON }
        return listOf(
            HealthItem(
                "hardening",
                RiskLevel.SAFE,
                R.string.health_hardening_title,
                text,
                Intent(Settings.ACTION_SECURITY_SETTINGS),
                tipAction = action,
            ),
        )
    }

    /** Phase 27.1: the security chip's report; no row when the phone has none (emulator). */
    private fun systemItem(state: SystemState): List<HealthItem> {
        val level = SystemRules.level(state) ?: return emptyList()
        val text =
            when (state) {
                SystemState.ORIGINAL -> R.string.health_system_ok
                SystemState.OPEN -> R.string.health_system_open
                SystemState.OTHER_SYSTEM -> R.string.health_system_other
                SystemState.PATCH_BEHIND -> R.string.health_system_patch
                else -> R.string.health_system_unsure
            }
        val fix = Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).takeIf { state == SystemState.PATCH_BEHIND }
        val arg = Build.VERSION.SECURITY_PATCH.takeIf { state == SystemState.PATCH_BEHIND }
        return listOf(HealthItem("system", level, R.string.health_system_title, text, fix, textArg = arg))
    }
}
