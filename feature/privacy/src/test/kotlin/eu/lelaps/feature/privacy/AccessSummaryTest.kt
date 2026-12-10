package eu.lelaps.feature.privacy

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessSummaryTest {
    private fun app(
        label: String,
        vararg granted: String,
        notifications: Boolean = false,
        screen: Boolean = false,
    ) = AppGrants("pkg.$label", label, granted.toSet(), notifications, screen)

    @Test
    fun `background location counts as all the time, not as while in use`() {
        val a = app("Maps", Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        assertEquals(setOf(AccessGroup.LOCATION_ALWAYS), AccessSummary.groupsOf(a))
    }

    @Test
    fun `coarse location alone counts as while in use`() {
        val a = app("Weather", Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(setOf(AccessGroup.LOCATION_IN_USE), AccessSummary.groupsOf(a))
    }

    @Test
    fun `background permission without location itself gives nothing`() {
        assertTrue(AccessSummary.groupsOf(app("Odd", Manifest.permission.ACCESS_BACKGROUND_LOCATION)).isEmpty())
    }

    @Test
    fun `camera microphone contacts sms call log`() {
        val a =
            app(
                "Chat",
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_CALL_LOG,
            )
        assertEquals(
            setOf(
                AccessGroup.CAMERA,
                AccessGroup.MICROPHONE,
                AccessGroup.CONTACTS,
                AccessGroup.SMS,
                AccessGroup.CALL_LOG,
            ),
            AccessSummary.groupsOf(a),
        )
    }

    @Test
    fun `photos from old and new storage permissions`() {
        assertEquals(
            setOf(AccessGroup.PHOTOS),
            AccessSummary.groupsOf(app("Gallery", "android.permission.READ_MEDIA_IMAGES")),
        )
        assertEquals(
            setOf(AccessGroup.PHOTOS),
            AccessSummary.groupsOf(app("Old", Manifest.permission.READ_EXTERNAL_STORAGE)),
        )
    }

    @Test
    fun `only some photos chosen by the user is not counted`() {
        assertTrue(
            AccessSummary.groupsOf(app("Pick", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")).isEmpty(),
        )
    }

    @Test
    fun `notification access and accessibility`() {
        assertEquals(setOf(AccessGroup.NOTIFICATIONS), AccessSummary.groupsOf(app("Watch", notifications = true)))
        assertEquals(setOf(AccessGroup.SCREEN), AccessSummary.groupsOf(app("Helper", screen = true)))
    }

    @Test
    fun `summary keeps group order, skips empty groups, sorts apps by name`() {
        val s =
            AccessSummary.summary(
                listOf(
                    app("zoom", Manifest.permission.RECORD_AUDIO),
                    app("Alpha", Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA),
                    app("Beta"),
                ),
            )
        assertEquals(listOf(AccessGroup.CAMERA, AccessGroup.MICROPHONE), s.keys.toList())
        assertEquals(listOf("Alpha", "zoom"), s.getValue(AccessGroup.MICROPHONE).map { it.label })
    }
}
