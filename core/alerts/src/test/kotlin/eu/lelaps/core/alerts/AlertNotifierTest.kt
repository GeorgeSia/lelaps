package eu.lelaps.core.alerts

import android.Manifest
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.common.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class AlertNotifierTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Test
    fun `creates four channels`() {
        AndroidAlertNotifier(app)
        assertEquals(4, manager.notificationChannels.size)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel("danger").importance)
    }

    @Test
    fun `shows danger alert on danger channel`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val shown = AndroidAlertNotifier(app).show(Alert("call", RiskLevel.DANGER, "Scam call", "Hang up."))
        assertTrue(shown)
        val n = shadowOf(manager).allNotifications.single()
        assertEquals("danger", n.channelId)
    }

    @Test
    fun `same key replaces alert`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = AndroidAlertNotifier(app)
        notifier.show(Alert("wifi", RiskLevel.CAUTION, "Open Wi-Fi", "a"))
        notifier.show(Alert("wifi", RiskLevel.CAUTION, "Open Wi-Fi", "b"))
        assertEquals(1, shadowOf(manager).allNotifications.size)
        notifier.cancel("wifi")
        assertEquals(0, shadowOf(manager).allNotifications.size)
    }

    @Test
    @Config(sdk = [34])
    fun `actions that lower protection ask to unlock the phone first`() {
        // Security check M6: "Pause on this network" and "Open anyway" worked from the lock screen.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val intent =
            android.app.PendingIntent.getBroadcast(
                app,
                0,
                android.content.Intent("x"),
                android.app.PendingIntent.FLAG_IMMUTABLE,
            )
        AndroidAlertNotifier(app).show(
            Alert(
                "net",
                RiskLevel.CAUTION,
                "t",
                "b",
                action = AlertAction("Pause", intent, needsUnlock = true),
                secondaryAction = AlertAction("Help", intent),
            ),
        )
        val actions = shadowOf(manager).allNotifications.single().actions
        assertTrue(actions[0].isAuthenticationRequired)
        assertFalse(actions[1].isAuthenticationRequired)
    }

    @Test
    @Config(sdk = [34])
    fun `no permission means no alert`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(AndroidAlertNotifier(app).show(Alert("x", RiskLevel.DANGER, "t", "b")))
    }
}
