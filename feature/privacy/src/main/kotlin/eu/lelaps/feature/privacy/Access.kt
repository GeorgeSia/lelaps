package eu.lelaps.feature.privacy

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.ui.status.StatusRefresh
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Kinds of access shown in "Who can see what" (privacy idea 6), in screen order. */
enum class AccessGroup {
    LOCATION_ALWAYS,
    LOCATION_IN_USE,
    CAMERA,
    MICROPHONE,
    CONTACTS,
    SMS,
    CALL_LOG,
    PHOTOS,
    NOTIFICATIONS,
    SCREEN,
}

/** What one app is allowed right now. */
data class AppGrants(
    val packageName: String,
    val label: String,
    /** Granted permissions (runtime permissions the user allowed). */
    val granted: Set<String>,
    /** Notification access: reads every notification, also message texts and codes. */
    val readsNotifications: Boolean,
    /** Accessibility: sees and can use everything on the screen. */
    val seesScreen: Boolean,
)

/** Pure rules: testable without Android. */
object AccessSummary {
    private const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
    private const val READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"

    private val LOCATION = setOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    private val SMS = setOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    // "Only some photos" (Android 14) is the user's own choice of photos: not counted.
    private val PHOTOS = setOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, Manifest.permission.READ_EXTERNAL_STORAGE)

    fun groupsOf(app: AppGrants): Set<AccessGroup> {
        val g = app.granted
        return buildSet {
            if (g.any { it in LOCATION }) {
                add(
                    if (Manifest.permission.ACCESS_BACKGROUND_LOCATION in g) {
                        AccessGroup.LOCATION_ALWAYS
                    } else {
                        AccessGroup.LOCATION_IN_USE
                    },
                )
            }
            if (Manifest.permission.CAMERA in g) add(AccessGroup.CAMERA)
            if (Manifest.permission.RECORD_AUDIO in g) add(AccessGroup.MICROPHONE)
            if (Manifest.permission.READ_CONTACTS in g) add(AccessGroup.CONTACTS)
            if (g.any { it in SMS }) add(AccessGroup.SMS)
            if (Manifest.permission.READ_CALL_LOG in g) add(AccessGroup.CALL_LOG)
            if (g.any { it in PHOTOS }) add(AccessGroup.PHOTOS)
            if (app.readsNotifications) add(AccessGroup.NOTIFICATIONS)
            if (app.seesScreen) add(AccessGroup.SCREEN)
        }
    }

    /** Group → apps (by name), only groups with apps, in [AccessGroup] order. */
    fun summary(apps: List<AppGrants>): Map<AccessGroup, List<AppGrants>> {
        val byGroup = apps.flatMap { a -> groupsOf(a).map { it to a } }.groupBy({ it.first }, { it.second })
        return AccessGroup.entries
            .mapNotNull { g -> byGroup[g]?.let { list -> g to list.sortedBy { it.label.lowercase() } } }
            .toMap()
    }
}

/**
 * Reads what apps are allowed. Apps the user installed, plus preinstalled apps the user can open
 * (Maps, browser…); not Android's own parts, not Lelaps. Needs QUERY_ALL_PACKAGES (declared).
 */
object AccessReader {
    fun read(context: Context): List<AppGrants> {
        val pm = context.packageManager
        val launcher =
            queryLauncher(pm)
                .map { it.activityInfo.packageName }
                .toSet()
        val listeners = NotificationManagerCompat.getEnabledListenerPackages(context)
        val screen =
            Settings.Secure
                .getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')
                ?.mapNotNull { ComponentName.unflattenFromString(it)?.packageName }
                ?.toSet()
                .orEmpty()
        return installed(pm).mapNotNull { p ->
            val info = p.applicationInfo ?: return@mapNotNull null
            val system = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
            if (p.packageName == context.packageName || (system && p.packageName !in launcher)) return@mapNotNull null
            AppGrants(
                packageName = p.packageName,
                label = pm.getApplicationLabel(info).toString(),
                granted = granted(p),
                readsNotifications = p.packageName in listeners,
                seesScreen = p.packageName in screen,
            )
        }
    }

    private fun granted(p: PackageInfo): Set<String> {
        val requested = p.requestedPermissions ?: return emptySet()
        val flags = p.requestedPermissionsFlags ?: return emptySet()
        return requested.indices
            .filter { it < flags.size && flags[it] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
            .map { requested[it] }
            .toSet()
    }

    private fun queryLauncher(pm: PackageManager) =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).let { intent ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }

    private fun installed(pm: PackageManager): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }
}

/** Read again when Lelaps comes back (the user may have changed a permission in Android settings). */
@HiltViewModel
class AccessViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val dispatchers: DispatcherProvider,
    ) : ViewModel() {
        val summary: StateFlow<Map<AccessGroup, List<AppGrants>>?> =
            merge(flowOf(Unit), StatusRefresh.requested)
                .map { withContext(dispatchers.io) { AccessSummary.summary(AccessReader.read(context)) } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

        private companion object {
            const val STOP_MS = 5_000L
        }
    }
