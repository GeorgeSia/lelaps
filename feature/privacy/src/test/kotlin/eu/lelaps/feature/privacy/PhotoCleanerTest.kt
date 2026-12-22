package eu.lelaps.feature.privacy

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.File

/** Security check M3: any app can send a photo address to the photo cleaner. */
@RunWith(AndroidJUnit4::class)
class PhotoCleanerTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val cleanDir get() = File(app.cacheDir, "clean")

    @Test
    fun `an address that fails in any way gives no photo and no crash`() {
        // A SecurityException here crashed Lelaps, and website protection stopped with it.
        val refused = Uri.parse("content://other.app.photos/../../secret.jpg")
        shadowOf(app.contentResolver).registerInputStreamSupplier(refused) {
            throw SecurityException("Resolved path jumped beyond configured root")
        }
        assertNull(PhotoCleaner.clean(app, refused, 0))
        val broken = Uri.parse("content://other.app.photos/broken.jpg")
        shadowOf(app.contentResolver).registerInputStreamSupplier(broken) { throw IllegalStateException("x") }
        assertNull(PhotoCleaner.clean(app, broken, 1))
        assertTrue(cleanDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `Lelaps' own files are never read`() {
        val other = Uri.parse("content://other.app.photos/ok.jpg")
        shadowOf(app.contentResolver).registerInputStream(other, ByteArrayInputStream(TINY_JPEG))
        assertNotNull(PhotoCleaner.cleanFile(app, other, 0))
        listOf(
            "content://${app.packageName}.cleanphotos/clean/../../databases/lelaps.db",
            "content://10@${app.packageName}.cleanphotos/clean/x.jpg",
            "content://${app.packageName}/x",
            "file:///data/data/${app.packageName}/databases/lelaps.db",
        ).forEach { address ->
            val uri = Uri.parse(address)
            shadowOf(app.contentResolver).registerInputStream(uri, ByteArrayInputStream(TINY_JPEG))
            assertNull(address, PhotoCleaner.cleanFile(app, uri, 0))
        }
    }

    @Test
    fun `a photo over the size limit is not copied`() {
        val big = Uri.parse("content://other.app.photos/big.jpg")
        shadowOf(app.contentResolver).registerInputStream(big, ByteArrayInputStream(ByteArray(5_000)))
        assertNull(PhotoCleaner.clean(app, big, 0, maxBytes = 4_000))
        assertTrue(cleanDir.listFiles().orEmpty().isEmpty())
    }

    private companion object {
        /** A valid 1x1 grey JPEG. */
        val TINY_JPEG =
            (
                "FFD8FFE000104A46494600010101004800480000FFDB004300030202020202030202020303030304060404040404" +
                    "080606050609080A0A090809090A0C0F0C0A0B0E0B09090D110D0E0F101011100A0C12131210130F101010FFC9000B" +
                    "080001000101011100FFCC000600101005FFDA0008010100003F00D2CF20FFD9"
            ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
