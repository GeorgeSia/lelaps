package eu.lelaps.core.data.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAccessTest {
    @Test
    fun `Android's own parts are the system user ids, in every phone user`() {
        assertTrue(AppAccessRules.isAndroidPart(1000)) // system
        assertTrue(AppAccessRules.isAndroidPart(2000)) // Shell (USB debugging)
        assertTrue(AppAccessRules.isAndroidPart(1_002_000)) // Shell in a second phone user
        assertFalse(AppAccessRules.isAndroidPart(10_123)) // normal app
        assertFalse(AppAccessRules.isAndroidPart(1_010_123)) // normal app in a second phone user
        assertFalse(AppAccessRules.isAndroidPart(-1))
    }

    @Test
    fun `maps granted permissions to plain access kinds`() {
        val access =
            AppAccessRules.from(
                listOf(
                    "android.permission.ACCESS_FINE_LOCATION",
                    "android.permission.ACCESS_COARSE_LOCATION",
                    "android.permission.READ_CONTACTS",
                    "android.permission.RECORD_AUDIO",
                    "android.permission.INTERNET",
                ),
            )
        assertEquals(setOf(AppAccess.PRECISE_LOCATION, AppAccess.CONTACTS, AppAccess.MICROPHONE), access)
    }

    @Test
    fun `approximate location only when precise is not granted`() {
        assertEquals(
            setOf(AppAccess.APPROX_LOCATION),
            AppAccessRules.from(listOf("android.permission.ACCESS_COARSE_LOCATION")),
        )
    }

    @Test
    fun `background location, files and nearby devices`() {
        val access =
            AppAccessRules.from(
                listOf(
                    "android.permission.ACCESS_BACKGROUND_LOCATION",
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.BLUETOOTH_SCAN",
                    "android.permission.READ_SMS",
                    "android.permission.READ_CALL_LOG",
                    "android.permission.READ_CALENDAR",
                    "android.permission.CAMERA",
                ),
            )
        assertEquals(
            setOf(
                AppAccess.BACKGROUND_LOCATION,
                AppAccess.PHOTOS_FILES,
                AppAccess.NEARBY_DEVICES,
                AppAccess.SMS,
                AppAccess.CALL_LOG,
                AppAccess.CALENDAR,
                AppAccess.CAMERA,
            ),
            access,
        )
    }

    @Test
    fun `personal access is location, contacts, microphone, sms and call log`() {
        assertTrue(AppAccess.PRECISE_LOCATION.personal)
        assertTrue(AppAccess.BACKGROUND_LOCATION.personal)
        assertTrue(AppAccess.CONTACTS.personal)
        assertTrue(AppAccess.MICROPHONE.personal)
        assertTrue(AppAccess.SMS.personal)
        assertTrue(AppAccess.CALL_LOG.personal)
        assertFalse(AppAccess.APPROX_LOCATION.personal)
        assertFalse(AppAccess.NEARBY_DEVICES.personal)
    }

    @Test
    fun `no permissions means no access`() {
        assertTrue(AppAccessRules.from(emptyList()).isEmpty())
    }
}
