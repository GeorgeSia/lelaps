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
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.data.settings.TrustedApp
import eu.lelaps.core.lists.AppKeys
import eu.lelaps.core.lists.DomainSet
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

    /**
     * Signed with the phone's shared system key and named like a maker app (e.g. Galaxy Buds, Galaxy Watch,
     * Samsung Email). Samsung still uses its 2022-leaked key for these, so accessibility stays a caution.
     */
    PHONE_MAKER_SHARED_KEY,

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
    /** On the spyware or stalkerware lists (Phase 32). */
    val spy: SpyMatch = SpyMatch.NONE,
)

enum class MakerKind {
    NONE,

    /** Same key as a preinstalled app, not the shared system key. */
    OWN_KEY,

    /** The shared system (platform) key, with a maker package name and without full system rights. */
    SHARED_KEY,
}

/** Pure trust rules: testable without Android. */
object MakerTrust {
    /**
     * Is the app made by the phone maker?
     * - Same key as a preinstalled app (not the platform key): [MakerKind.OWN_KEY].
     * - Platform key: leaked platform keys signed malware in 2022, but Samsung still signs Buds, Watch and Email
     *   with it. Counts only with a maker package name and when the app does not run with full system rights.
     * Builds with public test keys trust nothing.
     */
    fun makerKind(
        appSigners: Set<String>,
        systemSigners: Set<String>,
        platformSigners: Set<String>,
        testKeys: Boolean,
        packageName: String,
        makerPrefixes: Set<String>,
        systemUid: Boolean,
    ): MakerKind =
        when {
            testKeys -> MakerKind.NONE
            appSigners.any { it in systemSigners && it !in platformSigners } -> MakerKind.OWN_KEY
            appSigners.any { it in platformSigners } &&
                !systemUid &&
                makerPrefixes.any { packageName.startsWith(it) } -> MakerKind.SHARED_KEY
            else -> MakerKind.NONE
        }

    /**
     * The installer to believe. The recorded installer can be faked over a cable
     * ("pm install -i com.android.vending"), but Android 11+ also records who really started
     * the install: when the two differ, the real starter counts.
     */
    fun realInstaller(
        installing: String?,
        initiating: String?,
    ): String? = if (initiating == null || initiating == installing) installing else initiating

    /**
     * Security check L3: put on the phone by hand (an APK file through the installer screen, a cable, or another
     * app that installs apps), not by a store or the phone's own setup. Only clear cases count, so a maker app
     * that came with the phone (no installer, or a preinstalled one) is not flagged.
     */
    fun sideloaded(
        installing: String?,
        initiating: String?,
        isPreinstalled: (String) -> Boolean,
    ): Boolean {
        val real = realInstaller(installing, initiating) ?: return false
        return installing in BY_HAND || real in BY_HAND || !isPreinstalled(real)
    }

    /** The installer screens and the cable (adb). */
    private val BY_HAND =
        setOf(
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller",
        )

    fun isMakerStore(
        installer: String?,
        makerStores: Set<String>,
        isPreinstalled: (String) -> Boolean,
    ): Boolean = installer != null && installer in makerStores && isPreinstalled(installer)

    fun source(
        isPlay: Boolean,
        makerKind: MakerKind,
        isMakerStore: Boolean,
    ): InstallSource =
        when {
            makerKind == MakerKind.OWN_KEY -> InstallSource.PHONE_MAKER
            makerKind == MakerKind.SHARED_KEY -> InstallSource.PHONE_MAKER_SHARED_KEY
            isPlay -> InstallSource.PLAY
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

    /** Package name starts of phone-maker apps; used only for apps signed with the shared system key. */
    val DEFAULT_MAKER_PREFIXES =
        setOf(
            "com.samsung.",
            "com.sec.",
            "com.huawei.",
            "com.hihonor.",
            "com.miui.",
            "com.xiaomi.",
            "com.oppo.",
            "com.coloros.",
            "com.heytap.",
            "com.oplus.",
            "com.oneplus.",
            "com.vivo.",
            "com.bbk.",
            "com.motorola.",
            "com.lge.",
            "com.sonymobile.",
            "com.asus.",
            "com.lenovo.",
            "com.nothing.",
        )
}

/** An app on the spyware or stalkerware lists (Phase 32). */
enum class SpyMatch {
    NONE,

    /** On the stalkerware list (name or signing key). */
    STALKERWARE,

    /**
     * On the spyware list (name or signing key) but installed from Play or a maker store, or signed like the
     * phone maker (name only, security check L3): names there are unique and stores check apps, so it may be the
     * real app; one wrong list entry must not flag a popular app for good, so the owner can decide.
     */
    SPYWARE_NAME,

    /** On the spyware list and installed from anywhere else. */
    SPYWARE,
}

/** The help steps for an app on a spyware list (a [eu.lelaps.core.ui.DeepLink] route), or null. */
fun AuditedApp.helpRoute(): String? =
    when (spy) {
        SpyMatch.SPYWARE, SpyMatch.SPYWARE_NAME -> eu.lelaps.core.ui.DeepLink.SPYWARE_HELP
        SpyMatch.STALKERWARE -> eu.lelaps.core.ui.DeepLink.STALKERWARE_HELP
        SpyMatch.NONE -> null
    }

/** "I trust this app" is offered unless the app is known harmful or known spyware. */
fun AuditedApp.canTrust(): Boolean = !knownMalware && spy != SpyMatch.SPYWARE && signer != null

/** Pure list rules (Phase 32). */
object SpywareRules {
    fun match(
        source: InstallSource,
        nameOnSpyList: Boolean,
        certOnSpyList: Boolean,
        nameOnStalkerList: Boolean,
        certOnStalkerList: Boolean,
    ): SpyMatch {
        if (source == InstallSource.PHONE_MAKER || source == InstallSource.PHONE_MAKER_SHARED_KEY) {
            // Security check L3: leaked maker keys signed malware, so these apps are checked too, by name only:
            // their key may be the shared system key, which also signs Galaxy Buds and Watch. Yellow at most, so a
            // wrong list entry can never make a maker app red.
            return when {
                nameOnSpyList -> SpyMatch.SPYWARE_NAME
                nameOnStalkerList -> SpyMatch.STALKERWARE
                else -> SpyMatch.NONE
            }
        }
        val store = source == InstallSource.PLAY || source == InstallSource.MAKER_STORE
        return when {
            (certOnSpyList || nameOnSpyList) && store -> SpyMatch.SPYWARE_NAME
            certOnSpyList || nameOnSpyList -> SpyMatch.SPYWARE
            nameOnStalkerList || certOnStalkerList -> SpyMatch.STALKERWARE
            else -> SpyMatch.NONE
        }
    }
}

/** Pure rule for one app: testable without Android. */
object AuditRules {
    fun verdict(
        source: InstallSource,
        powers: AppPowers,
        knownMalware: Boolean,
        userTrusted: Boolean = false,
        spy: SpyMatch = SpyMatch.NONE,
        /** Put on the phone by hand ([MakerTrust.sideloaded]); only used for apps with the shared system key. */
        sideloaded: Boolean = false,
    ): Verdict {
        if (knownMalware) {
            return Verdict(RiskLevel.DANGER, listOf(ReasonCode.APP_KNOWN_MALWARE), UserAction.UNINSTALL_APP)
        }
        if (spy == SpyMatch.SPYWARE) {
            return Verdict(RiskLevel.DANGER, listOf(ReasonCode.APP_KNOWN_SPYWARE), UserAction.UNINSTALL_APP)
        }
        val base = powerVerdict(source, powers, userTrusted, sideloaded)
        val listReason =
            when (spy) {
                SpyMatch.SPYWARE_NAME -> ReasonCode.APP_SPYWARE_NAME
                SpyMatch.STALKERWARE -> ReasonCode.APP_STALKERWARE
                else -> return base
            }
        if (userTrusted) return base
        // The list makes it at least yellow; help first, because removing stalkerware can warn the person behind it.
        return Verdict(base.level.max(RiskLevel.CAUTION), listOf(listReason) + base.reasons, UserAction.GET_HELP)
    }

    private fun powerVerdict(
        source: InstallSource,
        powers: AppPowers,
        userTrusted: Boolean,
        sideloaded: Boolean,
    ): Verdict {
        if (userTrusted || source == InstallSource.PHONE_MAKER) {
            return Verdict(RiskLevel.SAFE, emptyList(), UserAction.NONE)
        }
        if (source == InstallSource.PHONE_MAKER_SHARED_KEY) return sharedKeyVerdict(powers, sideloaded)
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

    /**
     * Samsung still signs Buds, Watch and Email with its 2022-leaked system key: they stay safe with notification
     * access or device admin (Samsung Email), and accessibility is a caution. An app on that key that was put on
     * the phone by hand is a caution with any power (security check L3: malware signed with a leaked key and
     * named like a maker app). Never red: people also install real maker apps by hand.
     */
    private fun sharedKeyVerdict(
        powers: AppPowers,
        sideloaded: Boolean,
    ): Verdict {
        val reasons = mutableListOf<ReasonCode>()
        if (powers.accessibility) reasons += ReasonCode.APP_ACCESSIBILITY
        if (sideloaded) {
            if (powers.deviceAdmin) reasons += ReasonCode.APP_DEVICE_ADMIN
            if (powers.notificationAccess) reasons += ReasonCode.APP_NOTIFICATION_ACCESS
            if (powers.overlay) reasons += ReasonCode.APP_OVERLAY
            if (reasons.isNotEmpty()) reasons += ReasonCode.APP_NOT_FROM_PLAY
        }
        return if (reasons.isEmpty()) {
            Verdict(RiskLevel.SAFE, emptyList(), UserAction.NONE)
        } else {
            Verdict(RiskLevel.CAUTION, reasons, UserAction.REVIEW_APP)
        }
    }
}

/** Reads installed apps and their powers. Needs QUERY_ALL_PACKAGES (declared as security app). */
class AppAudit(
    private val context: Context,
    private val malwareList: () -> HashSetFile? = { null },
    private val trustedApps: List<TrustedApp> = emptyList(),
    private val makerStores: Set<String> = MakerTrust.DEFAULT_MAKER_STORES,
    private val makerPrefixes: Set<String> = MakerTrust.DEFAULT_MAKER_PREFIXES,
    private val spywareApps: DomainSet = DomainSet.EMPTY,
    private val stalkerwareApps: DomainSet = DomainSet.EMPTY,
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
        val platform = all.firstOrNull { it.packageName == PLATFORM_PACKAGE }?.let(::signers).orEmpty()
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
            val (installing, initiating) = installers(pkg)
            val installer = MakerTrust.realInstaller(installing, initiating)
            val makerStore = MakerTrust.isMakerStore(installer, makerStores) { it in preinstalled }
            val source =
                MakerTrust.source(
                    isPlay = installer in PLAY_INSTALLERS,
                    makerKind =
                        MakerTrust.makerKind(
                            appSigners = keys,
                            systemSigners = systemSigners,
                            platformSigners = platform,
                            testKeys = testKeys,
                            packageName = pkg,
                            makerPrefixes = makerPrefixes,
                            systemUid = info.uid == Process.SYSTEM_UID,
                        ),
                    isMakerStore = makerStore,
                )
            val trusted = MakerTrust.isUserTrusted(pkg, keys, trustedApps)
            val bad = malware != null && apkHash(info)?.let { malware.containsHash(it) } == true
            val certKeys =
                listSigners(p, "SHA-256").mapNotNull(AppKeys::cert256) +
                    listSigners(p, "SHA-1").mapNotNull(AppKeys::cert1)
            val nameKey = AppKeys.pkg(pkg)
            val spy =
                SpywareRules.match(
                    source = source,
                    nameOnSpyList = nameKey != null && spywareApps.containsExact(nameKey),
                    certOnSpyList = certKeys.any(spywareApps::containsExact),
                    nameOnStalkerList = nameKey != null && stalkerwareApps.containsExact(nameKey),
                    certOnStalkerList = certKeys.any(stalkerwareApps::containsExact),
                )
            if (spy != SpyMatch.NONE) Log.w(TAG, "app on a spyware list: $spy")
            AuditedApp(
                packageName = pkg,
                label = label(info),
                source = source,
                powers = powers,
                knownMalware = bad,
                userTrusted = trusted,
                signer = keys.minOrNull(),
                verdict =
                    AuditRules.verdict(
                        source,
                        powers,
                        bad,
                        trusted,
                        spy,
                        sideloaded = MakerTrust.sideloaded(installing, initiating) { it in preinstalled },
                    ),
                spy = spy,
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

    /** The installing and the initiating package (Android 11+; before, only the installing one). */
    private fun installers(pkg: String): Pair<String?, String?> =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(pkg)
                info.installingPackageName to info.initiatingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg) to null
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null to null
        } catch (_: IllegalArgumentException) {
            null to null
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

        private const val TAG = "AppAudit"

        /** SHA-256 (hex, or [algorithm]) of each signing key of the app. */
        fun signers(
            p: PackageInfo,
            algorithm: String = "SHA-256",
        ): Set<String> {
            val info = p.signingInfo ?: return emptySet()
            return info.apkContentsSigners.orEmpty().map { digest(it, algorithm) }.toSet()
        }

        /**
         * The keys to check against the spyware lists: the current ones and, after a key change, the older ones
         * (an app can change its key and still be the same app; review M6). Trust still uses [signers] only.
         */
        fun listSigners(
            p: PackageInfo,
            algorithm: String,
        ): Set<String> {
            val info = p.signingInfo ?: return emptySet()
            val history =
                if (info.hasMultipleSigners()) emptyList() else info.signingCertificateHistory.orEmpty().toList()
            return listKeys(signers(p, algorithm), history.map { digest(it, algorithm) })
        }

        fun listKeys(
            current: Set<String>,
            history: List<String>,
        ): Set<String> = current + history

        private fun digest(
            cert: android.content.pm.Signature,
            algorithm: String,
        ): String =
            MessageDigest.getInstance(algorithm).digest(cert.toByteArray()).joinToString("") {
                "%02x".format(it)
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
