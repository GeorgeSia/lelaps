package eu.lelaps.core.data.apps

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import eu.lelaps.core.common.Log

/** Personal data an app can reach on the phone (granted permissions only). v1.2 privacy report. */
enum class AppAccess(
    /** Very personal: shown with a caution when the app also talks to ad trackers. */
    val personal: Boolean,
) {
    PRECISE_LOCATION(true),
    APPROX_LOCATION(false),
    BACKGROUND_LOCATION(true),
    CONTACTS(true),
    MICROPHONE(true),
    CAMERA(false),
    SMS(true),
    CALL_LOG(true),
    CALENDAR(false),
    PHOTOS_FILES(false),
    NEARBY_DEVICES(false),
}

/** Pure mapping from permission names to [AppAccess]. */
object AppAccessRules {
    private const val P = "android.permission."
    private val map =
        mapOf(
            P + "ACCESS_FINE_LOCATION" to AppAccess.PRECISE_LOCATION,
            P + "ACCESS_COARSE_LOCATION" to AppAccess.APPROX_LOCATION,
            P + "ACCESS_BACKGROUND_LOCATION" to AppAccess.BACKGROUND_LOCATION,
            P + "READ_CONTACTS" to AppAccess.CONTACTS,
            P + "RECORD_AUDIO" to AppAccess.MICROPHONE,
            P + "CAMERA" to AppAccess.CAMERA,
            P + "READ_SMS" to AppAccess.SMS,
            P + "RECEIVE_SMS" to AppAccess.SMS,
            P + "READ_CALL_LOG" to AppAccess.CALL_LOG,
            P + "READ_CALENDAR" to AppAccess.CALENDAR,
            P + "READ_EXTERNAL_STORAGE" to AppAccess.PHOTOS_FILES,
            P + "READ_MEDIA_IMAGES" to AppAccess.PHOTOS_FILES,
            P + "READ_MEDIA_VIDEO" to AppAccess.PHOTOS_FILES,
            P + "READ_MEDIA_VISUAL_USER_SELECTED" to AppAccess.PHOTOS_FILES,
            P + "BLUETOOTH_SCAN" to AppAccess.NEARBY_DEVICES,
            P + "NEARBY_WIFI_DEVICES" to AppAccess.NEARBY_DEVICES,
        )

    fun from(granted: Collection<String>): Set<AppAccess> {
        val out = granted.mapNotNull { map[it] }.toMutableSet()
        if (AppAccess.PRECISE_LOCATION in out) out -= AppAccess.APPROX_LOCATION
        return out
    }

    /**
     * Android's own parts (system, Shell for USB debugging…) run with user ids below the first app id.
     * They hold many permissions on every phone, so listing them only scares people (QA C11).
     */
    fun isAndroidPart(uid: Int): Boolean = uid >= 0 && uid % PER_USER_RANGE < FIRST_APPLICATION_UID

    // Same values as android.os.UserHandle.PER_USER_RANGE and Process.FIRST_APPLICATION_UID (kept pure for tests).
    private const val PER_USER_RANGE = 100_000
    private const val FIRST_APPLICATION_UID = 10_000
}

/** Reads granted permissions of installed apps. Needs QUERY_ALL_PACKAGES (declared). */
class AppAccessReader(
    private val context: Context,
) {
    fun accessOf(packageName: String): Set<AppAccess> {
        val info =
            try {
                packageInfo(packageName)
            } catch (_: PackageManager.NameNotFoundException) {
                return emptySet()
            } catch (e: SecurityException) {
                Log.w(TAG, "cannot read permissions: ${e.javaClass.simpleName}")
                return emptySet()
            }
        val names = info.requestedPermissions.orEmpty()
        val flags = info.requestedPermissionsFlags ?: IntArray(0)
        val granted =
            names.filterIndexed { i, _ ->
                i < flags.size && flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
            }
        return AppAccessRules.from(granted)
    }

    /** True for Android's own parts such as Shell; false for apps and for names that are not installed. */
    fun isAndroidPart(packageName: String): Boolean =
        try {
            AppAccessRules.isAndroidPart(context.packageManager.getApplicationInfo(packageName, 0).uid)
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    private fun packageInfo(pkg: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                pkg,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
        }

    private companion object {
        const val TAG = "AppAccess"
    }
}
