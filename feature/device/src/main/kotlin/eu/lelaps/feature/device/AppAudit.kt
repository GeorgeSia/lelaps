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
import eu.lelaps.core.data.settings.TrustedApp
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

/** Where an app came from (v1.1: phone-maker apps and stores count as trusted sources). */
enum class InstallSource {
    /** Google Play. */
    PLAY,

    /** Signed by the same company as apps that came with the phone (e.g. Samsung, Google). */
    PHONE_MAKER,

    /** The phone maker's own app store (e.g. Galaxy Store), preinstalled. */
    MAKER_STORE,

    /** Anywhere else (website, file, unknown store). */
    OTHER,
}

data class AuditedApp(
    val packageName: String,
    val label: String,
    val source: InstallSource,
    val powers: AppPowers,
    val knownMalware: Boolean,
    val userTrusted: Boolean,
    /** SHA-256 (hex) of the app's signing key; used for "I trust this app". */
    val signer: String?,
    val verdict: Verdict,
)

/** Pure trust rules: testable without Android. */
object MakerTrust {
    /**
     * True when the app's key equals the key of an app that came with the phone.
     * [excluded] holds the platform key: leaked platform keys signed malware in 2022.
     * Builds with public test keys trust nothing.
     */
    fun isMakerApp(
        appSigners: Set<String>,
        systemSigners: Set<String>,
        excluded: Set<String>,
        testKeys: Boolean,
    ): Boolean = !testKeys && appSigners.any { it in systemSigners && it !in excluded }

    fun isMakerStore(
        installer: String?,
        makerStores: Set<String>,
        isPreinstalled: (String) -> Boolean,
    ): Boolean = installer != null && installer in makerStores && isPreinstalled(installer)

    fun source(
        isPlay: Boolean,
        isMakerApp: Boolean,
        isMakerStore: Boolean,
    ): InstallSource =
        when {
            isPlay -> InstallSource.PLAY
            isMakerApp -> InstallSource.PHONE_MAKER
            isMakerStore -> InstallSource.MAKER_STORE
            else -> InstallSource.OTHER
        }

    fun isUserTrusted(
        packageName: String,
        appSigners: Set<String>,
        trusted: List<TrustedApp>,
    ): Boolean = trusted.any { it.packageName == packageName && it.signer in appSigners }

    /** Used when the global pack has no list yet. */
    val DEFAULT_MAKER_STORES =
        setOf(
            "com.sec.android.app.samsungapps",
            "com.huawei.appmarket",
            "com.hihonor.appmarket",
            "com.xiaomi.market",
            "com.xiaomi.mipicks",
            "com.heytap.market",
            "com.oppo.market",
            "com.bbk.appstore",
        )
}

/** Pure rule for one app: testable without Android. */
object AuditRules {
    fun verdict(
        source: InstallSource,
        powers: AppPowers,
        knownMalware: Boolean,
        userTrusted: Boolean = false,
    ): Verdict {
        if (knownMalware) {
            return Verdict(RiskLevel.DANGER, listOf(ReasonCode.APP_KNOWN_MALWARE), UserAction.UNINSTALL_APP)
        }
        if (userTrusted || source == InstallSource.PHONE_MAKER) {
            return Verdict(RiskLevel.SAFE, emptyList(), UserAction.NONE)
        }
        val trustedSource = source == InstallSource.PLAY || source == InstallSource.MAKER_STORE
        val reasons = mutableListOf<ReasonCode>()
        if (powers.accessibility) reasons += ReasonCode.APP_ACCESSIBILITY
        if (powers.deviceAdmin) reasons += ReasonCode.APP_DEVICE_ADMIN
        if (powers.notificationAccess) reasons += ReasonCode.APP_NOTIFICATION_ACCESS
        if (powers.overlay) reasons += ReasonCode.APP_OVERLAY
        val controlPower = powers.accessibility || powers.deviceAdmin
        val anyPower = controlPower || powers.notificationAccess || powers.overlay
        if (!trustedSource && anyPower) reasons += ReasonCode.APP_NOT_FROM_PLAY
        val level =
            when {
                !trustedSource && controlPower -> RiskLevel.DANGER
                !trustedSource && anyPower -> RiskLevel.CAUTION
                trustedSource && controlPower -> RiskLevel.CAUTION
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
    private val trustedApps: List<TrustedApp> = emptyList(),
    private val makerStores: Set<String> = MakerTrust.DEFAULT_MAKER_STORES,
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
        val all = installedPackages(PackageManager.GET_SIGNING_CERTIFICATES)
        val systemSigners = systemSigners(all)
        val excluded = all.firstOrNull { it.packageName == PLATFORM_PACKAGE }?.let(::signers).orEmpty()
        val testKeys = Build.TAGS?.contains("test-keys") == true
        val preinstalled = all.filter { it.isSystem() }.map { it.packageName }.toSet()
        return all.filter { !it.isSystem() && it.packageName != context.packageName }.mapNotNull { p ->
            val info = p.applicationInfo ?: return@mapNotNull null
            val pkg = p.packageName
            val keys = signers(p)
            val powers =
                AppPowers(
                    accessibility = pkg in accessibility,
                    overlay = canOverlay(info),
                    deviceAdmin = pkg in admins,
                    notificationAccess = pkg in listeners,
                )
            val installer = installer(pkg)
            val source =
                MakerTrust.source(
                    isPlay = installer in PLAY_INSTALLERS,
                    isMakerApp = MakerTrust.isMakerApp(keys, systemSigners, excluded, testKeys),
                    isMakerStore = MakerTrust.isMakerStore(installer, makerStores) { it in preinstalled },
                )
            val trusted = MakerTrust.isUserTrusted(pkg, keys, trustedApps)
            val bad = malware != null && apkHash(info)?.let { malware.containsHash(it) } == true
            AuditedApp(
                packageName = pkg,
                label = label(info),
                source = source,
                powers = powers,
                knownMalware = bad,
                userTrusted = trusted,
                signer = keys.minOrNull(),
                verdict = AuditRules.verdict(source, powers, bad, trusted),
            )
        }
    }

    /** Keys of apps that came with the phone. Cached: they change only with a system update. */
    private fun systemSigners(all: List<PackageInfo>): Set<String> =
        cachedSystemSigners ?: all
            .filter { it.isSystem() }
            .flatMap { signers(it) }
            .toSet()
            .also { cachedSystemSigners = it }

    private fun PackageInfo.isSystem(): Boolean = (applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0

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
        private const val PLATFORM_PACKAGE = "android"

        @Volatile private var cachedSystemSigners: Set<String>? = null

        /** SHA-256 (hex) of each signing key of the app. */
        fun signers(p: PackageInfo): Set<String> {
            val info = p.signingInfo ?: return emptySet()
            val md = MessageDigest.getInstance("SHA-256")
            return info.apkContentsSigners
                .orEmpty()
                .map { cert -> md.digest(cert.toByteArray()).joinToString("") { "%02x".format(it) } }
                .toSet()
        }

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
