package eu.lelaps.feature.device

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.lists.HashSetFile
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Powerful access an app has (plan F14). */
data class AppPowers(
    val accessibility: Boolean = false,
    val overlay: Boolean = false,
    val deviceAdmin: Boolean = false,
    val notificationAccess: Boolean = false,
)

data class AuditedApp(
    val packageName: String,
    val label: String,
    val fromPlay: Boolean,
    val powers: AppPowers,
    val knownMalware: Boolean,
    val verdict: Verdict,
)

/** Pure rule for one app: testable without Android. */
object AuditRules {
    fun verdict(
        fromPlay: Boolean,
        powers: AppPowers,
        knownMalware: Boolean,
    ): Verdict {
        val reasons = mutableListOf<ReasonCode>()
        if (knownMalware) reasons += ReasonCode.APP_KNOWN_MALWARE
        if (powers.accessibility) reasons += ReasonCode.APP_ACCESSIBILITY
        if (powers.deviceAdmin) reasons += ReasonCode.APP_DEVICE_ADMIN
        if (powers.notificationAccess) reasons += ReasonCode.APP_NOTIFICATION_ACCESS
        if (powers.overlay) reasons += ReasonCode.APP_OVERLAY
        val strongPower = powers.accessibility || powers.deviceAdmin || powers.notificationAccess
        if (!fromPlay && (strongPower || powers.overlay)) reasons += ReasonCode.APP_NOT_FROM_PLAY
        val level =
            when {
                knownMalware -> RiskLevel.DANGER
                !fromPlay && strongPower -> RiskLevel.DANGER
                !fromPlay && powers.overlay -> RiskLevel.CAUTION
                fromPlay && (powers.accessibility || powers.deviceAdmin) -> RiskLevel.CAUTION
                else -> RiskLevel.SAFE
            }
        val action =
            when (level) {
                RiskLevel.DANGER -> UserAction.UNINSTALL_APP
                RiskLevel.CAUTION -> UserAction.REVIEW_APP
                RiskLevel.SAFE -> UserAction.NONE
            }
        return Verdict(level, if (level == RiskLevel.SAFE) emptyList() else reasons, action)
    }
}

/** Reads installed apps and their powers. Needs QUERY_ALL_PACKAGES (declared as security app). */
class AppAudit(
    private val context: Context,
    private val malwareList: () -> HashSetFile? = { null },
) {
    private val pm = context.packageManager

    fun audit(): List<AuditedApp> {
        val accessibility = enabledComponents(Settings.Secure.getString(context.contentResolver, ACCESSIBILITY_KEY))
        val listeners = NotificationManagerCompat.getEnabledListenerPackages(context)
        val admins =
            context
                .getSystemService(DevicePolicyManager::class.java)
                ?.activeAdmins
                .orEmpty()
                .map { it.packageName }
                .toSet()
        val malware = malwareList()
        return userApps().map { info ->
            val pkg = info.packageName
            val powers =
                AppPowers(
                    accessibility = pkg in accessibility,
                    overlay = canOverlay(info),
                    deviceAdmin = pkg in admins,
                    notificationAccess = pkg in listeners,
                )
            val fromPlay = installer(pkg) in PLAY_INSTALLERS
            val bad = malware != null && apkHash(info)?.let { malware.containsHash(it) } == true
            AuditedApp(pkg, label(info), fromPlay, powers, bad, AuditRules.verdict(fromPlay, powers, bad))
        }
    }

    /** User apps (not system apps), except Lelaps. */
    fun userApps(): List<ApplicationInfo> =
        installedPackages(PackageManager.GET_PERMISSIONS)
            .mapNotNull { it.applicationInfo }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }

    /** Apps the user allowed to install other apps ("unknown sources", plan F17). */
    fun appsWithInstallPermission(): List<String> {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return emptyList()
        return installedPackages(PackageManager.GET_PERMISSIONS)
            .filter { it.requestedPermissions?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true }
            .mapNotNull { p ->
                val info = p.applicationInfo ?: return@mapNotNull null
                val allowed =
                    try {
                        ops.unsafeCheckOpNoThrow(OPSTR_INSTALL, info.uid, p.packageName) == AppOpsManager.MODE_ALLOWED
                    } catch (_: SecurityException) {
                        false
                    }
                if (allowed && info.flags and ApplicationInfo.FLAG_SYSTEM == 0) label(info) else null
            }
    }

    fun label(info: ApplicationInfo): String = pm.getApplicationLabel(info).toString()

    private fun installedPackages(flags: Int): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(flags)
        }

    private fun installer(pkg: String): String? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun canOverlay(info: ApplicationInfo): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return try {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, info.uid, info.packageName) ==
                AppOpsManager.MODE_ALLOWED
        } catch (_: SecurityException) {
            false
        }
    }

    private fun enabledComponents(value: String?): Set<String> =
        value
            ?.split(':')
            ?.mapNotNull { ComponentName.unflattenFromString(it)?.packageName }
            ?.toSet()
            .orEmpty()

    companion object {
        private const val ACCESSIBILITY_KEY = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        private const val OPSTR_INSTALL = "android:request_install_packages"
        val PLAY_INSTALLERS = setOf("com.android.vending", "com.google.android.packageinstaller.playstore")

        /** First 8 bytes of SHA-256 of the APK file (matches malware list format, plan F15). */
        fun apkHash(info: ApplicationInfo): Long? =
            try {
                val md = MessageDigest.getInstance("SHA-256")
                File(info.sourceDir).inputStream().use { input ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                    }
                }
                ByteBuffer.wrap(md.digest(), 0, 8).long
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
    }
}
