package eu.lelaps.feature.privacy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Security check L6: what ExifInterface leaves in a photo is removed too. */
class ImageScrubberTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun bytes(vararg parts: Any): ByteArray =
        ByteArrayOutputStream()
            .apply {
                parts.forEach { p ->
                    when (p) {
                        is ByteArray -> write(p)
                        is String -> write(p.toByteArray(Charsets.ISO_8859_1))
                        is Int -> write(p)
                        else -> error("part")
                    }
                }
            }.toByteArray()

    private fun segment(
        marker: Int,
        vararg payload: Any,
    ): ByteArray {
        val data = bytes(*payload)
        return bytes(0xFF, marker, (data.size + 2) shr 8, (data.size + 2) and 0xFF, data)
    }

    private fun scrub(input: ByteArray): Pair<ImageScrubber.Format?, ByteArray> {
        val format = ImageScrubber.formatOf(ByteArrayInputStream(input))
        val target = folder.newFile()
        val ok = format != null && ImageScrubber.scrub(ByteArrayInputStream(input), target, format)
        return (if (ok) format else null) to target.readBytes()
    }

    private val soi = bytes(0xFF, 0xD8)
    private val exif = segment(0xE1, "Exif", 0, 0, "MM-orientation")
    private val icc = segment(0xE2, "ICC_PROFILE", 0, 1, 1, "colours")
    private val tables =
        bytes(segment(0xDB, 0, "q"), segment(0xC0, 8, 0, 1, 0, 1, 1, 1, 0x11, 0), segment(0xC4, 0, "h"))

    // Picture data with a stuffed 0xFF and a restart marker, as in real photos.
    private val scan = bytes(segment(0xDA, 1, 1, 0, 0, 0x3F, 0), 0x12, 0xFF, 0x00, 0x34, 0xFF, 0xD0, 0x56)
    private val eoi = bytes(0xFF, 0xD9)

    @Test
    fun `a JPEG keeps its picture and loses place names, comments, XMP and what comes after it`() {
        val photo =
            bytes(
                soi,
                segment(0xE0, "JFIF", 0, 1, 1, 0, 0, 1, 0, 1, 1, 1, 9, 9, 9),
                exif,
                segment(0xE1, "http://ns.adobe.com/xap/1.0/", 0, "<x:xmpmeta>Athens</x:xmpmeta>"),
                segment(0xED, "Photoshop 3.0", 0, "8BIM city Thessaloniki"),
                icc,
                segment(0xE2, "MPF", 0, "second picture"),
                segment(0xFE, "Taken at home"),
                tables,
                scan,
                eoi,
                "ftypmp4 motion photo video, GPS Athens",
            )
        val (format, out) = scrub(photo)
        assertEquals(ImageScrubber.Format.JPEG, format)
        // JFIF stays, without its small picture.
        val jfif = segment(0xE0, "JFIF", 0, 1, 1, 0, 0, 1, 0, 1, 0, 0)
        assertArrayEquals(bytes(soi, jfif, exif, icc, tables, scan, eoi), out)
    }

    @Test
    fun `a PNG keeps its picture chunks and loses text, time and EXIF`() {
        fun chunk(
            type: String,
            data: String,
        ) = bytes(0, 0, 0, data.length, type, data, "CRC!")
        val signature = bytes(0x89, "PNG", 0x0D, 0x0A, 0x1A, 0x0A)
        val ihdr = chunk("IHDR", "1234567890123")
        val phys = chunk("pHYs", "123456789")
        val idat = chunk("IDAT", "pixels")
        val iend = chunk("IEND", "")
        val photo =
            bytes(
                signature,
                ihdr,
                chunk("tEXt", "Location\u0000Athens"),
                chunk("iTXt", "Author\u0000\u0000\u0000\u0000\u0000Maria"),
                chunk("zTXt", "Comment\u0000\u0000xx"),
                chunk("eXIf", "MM-gps"),
                chunk("tIME", "1234567"),
                phys,
                idat,
                iend,
                "after the end",
            )
        val (format, out) = scrub(photo)
        assertEquals(ImageScrubber.Format.PNG, format)
        assertArrayEquals(bytes(signature, ihdr, phys, idat, iend), out)
    }

    @Test
    fun `a WebP loses EXIF and XMP and its header still fits`() {
        fun le(n: Int) = bytes(n and 0xFF, (n shr 8) and 0xFF, (n shr 16) and 0xFF, n ushr 24)

        fun chunk(
            type: String,
            data: ByteArray,
        ) = bytes(type, le(data.size), data, if (data.size % 2 == 1) bytes(0) else bytes())

        fun webp(vararg chunks: ByteArray): ByteArray {
            val body = bytes("WEBP", *chunks)
            return bytes("RIFF", le(body.size), body)
        }
        val canvas = bytes(0, 0, 0, 1, 0, 0, 1, 0, 0)
        val picture = chunk("VP8 ", bytes("odd"))
        val photo =
            webp(
                chunk("VP8X", bytes(0x0C or 0x10, canvas)),
                picture,
                chunk("EXIF", bytes("MM-gps Athens")),
                chunk("XMP ", bytes("<x:xmpmeta>Athens</x:xmpmeta>")),
            )
        val (format, out) = scrub(photo)
        assertEquals(ImageScrubber.Format.WEBP, format)
        assertArrayEquals(webp(chunk("VP8X", bytes(0x10, canvas)), picture), out)
    }

    @Test
    fun `other formats and broken files are not cleaned`() {
        assertNull(ImageScrubber.formatOf(ByteArrayInputStream("GIF89a....".toByteArray())))
        assertNull(ImageScrubber.formatOf(ByteArrayInputStream(bytes(0, 0, 0, 0x18, "ftypheic"))))
        assertNull(ImageScrubber.formatOf(ByteArrayInputStream(ByteArray(0))))
        // Cut off before the end of the picture.
        assertNull(scrub(bytes(soi, exif, tables, scan)).first)
        assertNull(scrub(bytes(soi, 0xFF, 0xE1, 0x00)).first)
        assertFalse(scrub(bytes(soi, 0x12, 0x34)).first != null)
    }
}
