package eu.lelaps.feature.device

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.ui.status.ComponentStatus
import eu.lelaps.core.ui.status.Finding
import eu.lelaps.core.ui.status.FindingAction
import eu.lelaps.core.ui.status.ProtectionComponent
import eu.lelaps.core.ui.status.StatusRefresh
import eu.lelaps.core.ui.status.UiText
import eu.lelaps.core.ui.status.openSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** The keyboard in use (privacy idea 1). It sees everything typed: passwords, card numbers, messages. */
data class KeyboardInfo(
    val packageName: String,
    val label: String,
    /** Came with the phone. */
    val preinstalled: Boolean,
    val source: InstallSource,
    /** Asks for internet access. */
    val usesInternet: Boolean,
    /** In Lelaps' "no internet" apps, and website protection is on (the blocking runs there). */
    val internetBlocked: Boolean,
    val userTrusted: Boolean,
    /** Website protection is on, so "Block its internet" works. */
    val canBlock: Boolean,
)

/** Pure rule: testable without Android. */
object KeyboardRule {
    enum class Fix { NONE, BLOCK_INTERNET, CHANGE_KEYBOARD }

    data class Result(
        val level: RiskLevel,
        val fix: Fix,
    )

    /** Big keyboards from Google Play. Their makers publish how typing data is handled; no alert, fewer false alarms. */
    val WELL_KNOWN =
        setOf(
            "com.google.android.inputmethod.latin",
            "com.touchtype.swiftkey",
            "com.samsung.android.honeyboard",
        )

    private val SAFE = Result(RiskLevel.SAFE, Fix.NONE)

    fun check(k: KeyboardInfo): Result {
        val makerApp = k.source == InstallSource.PHONE_MAKER || k.source == InstallSource.PHONE_MAKER_SHARED_KEY
        val storeApp = k.source == InstallSource.PLAY || k.source == InstallSource.MAKER_STORE
        return when {
            k.preinstalled || makerApp || k.userTrusted -> SAFE
            !k.usesInternet || k.internetBlocked -> SAFE
            storeApp && k.packageName in WELL_KNOWN -> SAFE
            storeApp -> Result(RiskLevel.CAUTION, if (k.canBlock) Fix.BLOCK_INTERNET else Fix.CHANGE_KEYBOARD)
            else -> Result(RiskLevel.DANGER, Fix.CHANGE_KEYBOARD)
        }
    }
}

/** Reads the keyboard in use. Cheap: one app, no APK reading. */
object KeyboardReader {
    private const val TAG = "Keyboard"

    fun current(
        context: Context,
        s: AppSettings,
    ): KeyboardInfo? {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: return null
        val pkg = ComponentName.unflattenFromString(id)?.packageName ?: return null
        val pm = context.packageManager
        val p =
            try {
                packageInfo(pm, pkg)
            } catch (e: PackageManager.NameNotFoundException) {
                Log.w(TAG, "keyboard app not found", e)
                return null
            }
        val info = p.applicationInfo ?: return null
        val preinstalled = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val installer = installer(pm, pkg)
        val source =
            MakerTrust.source(
                isPlay = installer in AppAudit.PLAY_INSTALLERS,
                makerKind = MakerKind.NONE,
                isMakerStore =
                    MakerTrust.isMakerStore(installer, MakerTrust.DEFAULT_MAKER_STORES) { store ->
                        isPreinstalled(pm, store)
                    },
            )
        val webOn = s.webProtection
        return KeyboardInfo(
            packageName = pkg,
            label = pm.getApplicationLabel(info).toString(),
            preinstalled = preinstalled,
            source = source,
            usesInternet = p.requestedPermissions?.contains(Manifest.permission.INTERNET) == true,
            internetBlocked = webOn && pkg in s.appsWithoutInternet,
            userTrusted = MakerTrust.isUserTrusted(pkg, AppAudit.signers(p), s.trustedApps),
            canBlock = webOn,
        )
    }

    /** SHA-256 of the keyboard's signing key, for "I trust this keyboard". */
    fun signer(
        context: Context,
        pkg: String,
    ): String? =
        try {
            AppAudit.signers(packageInfo(context.packageManager, pkg)).minOrNull()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    private fun packageInfo(
        pm: PackageManager,
        pkg: String,
    ): PackageInfo {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        }
    }

    private fun isPreinstalled(
        pm: PackageManager,
        pkg: String,
    ): Boolean =
        try {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    private fun installer(
        pm: PackageManager,
        pkg: String,
    ): String? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(pkg)
                MakerTrust.realInstaller(info.installingPackageName, info.initiatingPackageName)
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}

/** Home: shown only when the keyboard in use could send what is typed. */
class KeyboardComponent(
    private val context: Context,
    private val settings: SettingsRepository,
    private val checker: AppChecker,
) : ProtectionComponent {
    override val order = 55
    override val title = R.string.keyboard_component_title
    override val showInGrid = false

    override val status: Flow<ComponentStatus> =
        merge(settings.settings.map { }, ticks(), StatusRefresh.requested)
            .map { statusNow() }
            .distinctUntilChangedBy { it.key }
            .flowOn(Dispatchers.Default)

    private suspend fun statusNow(): ComponentStatus {
        val kb = KeyboardReader.current(context, settings.current())
        val result = kb?.let(KeyboardRule::check)
        if (kb == null || result == null || result.level == RiskLevel.SAFE) {
            return ComponentStatus(RiskLevel.SAFE, R.string.keyboard_status_ok)
        }
        return ComponentStatus(result.level, R.string.keyboard_status_risk, findings = listOf(finding(kb, result)))
    }

    private fun finding(
        kb: KeyboardInfo,
        result: KeyboardRule.Result,
    ): Finding {
        val block =
            FindingAction(R.string.keyboard_block_internet) {
                settings.update { s -> s.copy(appsWithoutInternet = s.appsWithoutInternet + kb.packageName) }
                StatusRefresh.request()
            }
        val change =
            FindingAction(R.string.keyboard_change) { activity ->
                activity.openSafely(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        val trust =
            FindingAction(R.string.keyboard_trust) {
                checker.trust(kb.packageName, KeyboardReader.signer(context, kb.packageName))
                StatusRefresh.request()
            }
        val (main, others) =
            when (result.fix) {
                KeyboardRule.Fix.BLOCK_INTERNET -> block to listOf(change, trust)
                else -> change to listOfNotNull(if (kb.canBlock) block else null, trust)
            }
        val reasons =
            buildList {
                add(UiText.Res(R.string.keyboard_reason_sees))
                if (result.level == RiskLevel.DANGER) add(UiText.Res(R.string.keyboard_reason_not_play))
                if (kb.canBlock) add(UiText.Res(R.string.keyboard_reason_block_note))
            }
        return Finding(
            id = "keyboard:${kb.packageName}",
            level = result.level,
            title = UiText.Res(R.string.keyboard_finding_title, kb.label),
            reasons = reasons,
            action = main,
            more = others,
        )
    }

    private fun ticks(): Flow<Unit> =
        flow {
            while (true) {
                emit(Unit)
                delay(POLL_MS)
            }
        }

    private companion object {
        const val POLL_MS = 30_000L
    }
}
