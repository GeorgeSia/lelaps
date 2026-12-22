package eu.lelaps.feature.messages

import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Security check L7: removing a chat notification also hid the other messages it showed. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NotificationTextReaderTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun chat(vararg texts: String): android.app.Notification {
        // Not apply {}: NotificationCompat.Style has its own apply(builder) method.
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build())
        val nikos = Person.Builder().setName("Nikos").build()
        texts.forEachIndexed { i, t -> style.addMessage(t, i.toLong(), nikos) }
        return NotificationCompat
            .Builder(context, "chat")
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setStyle(style)
            .build()
    }

    @Test
    fun `a notification with only the scam message may be removed`() {
        val single = chat("Pay the fee today https://parcel-fee.test/gr")
        assertEquals("Pay the fee today https://parcel-fee.test/gr", NotificationTextReader.read(single.extras)?.text)
        assertTrue(NotificationTextReader.onlyOneMessage(single.extras))
        val plain =
            NotificationCompat
                .Builder(context, "sms")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle("5555")
                .setContentText("Pay the fee today")
                .build()
        assertTrue(NotificationTextReader.onlyOneMessage(plain.extras))
    }

    @Test
    fun `a chat notification that also shows other messages is kept`() {
        val many = chat("See you at 8", "Pay the fee today https://parcel-fee.test/gr")
        assertEquals("Pay the fee today https://parcel-fee.test/gr", NotificationTextReader.read(many.extras)?.text)
        assertFalse(NotificationTextReader.onlyOneMessage(many.extras))
    }
}
