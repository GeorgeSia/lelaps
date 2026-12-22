package eu.lelaps.feature.privacy

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Security check L6: photo data that ExifInterface leaves in place. JPEG: IPTC (place names, author), XMP,
 * comments, other app blocks, the small JFIF picture, and anything after the picture (a motion photo's video
 * can hold the place). PNG: text, time and EXIF chunks. WebP: EXIF and XMP chunks. Other formats (HEIC, GIF)
 * are not cleaned at all, so they are never shared as "clean". The picture itself is copied unchanged.
 */
internal object ImageScrubber {
    enum class Format(
        val extension: String,
        val mime: String,
    ) {
        JPEG("jpg", "image/jpeg"),
        PNG("png", "image/png"),
        WEBP("webp", "image/webp"),
    }

    /** The format from the first bytes, or null for one Lelaps cannot clean. */
    fun formatOf(input: InputStream): Format? {
        val head = ByteArray(HEAD)
        var n = 0
        while (n < HEAD) {
            val read = input.read(head, n, HEAD - n)
            if (read < 0) break
            n += read
        }

        fun at(
            offset: Int,
            text: String,
        ) = n >= offset + text.length && text.indices.all { head[offset + it] == text[it].code.toByte() }
        return when {
            n >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> Format.JPEG
            n >= PNG_SIGNATURE.size && head.copyOf(PNG_SIGNATURE.size).contentEquals(PNG_SIGNATURE) -> Format.PNG
            at(0, "RIFF") && at(8, "WEBP") -> Format.WEBP
            else -> null
        }
    }

    /** Writes [input] to [target] without that data. False when the file is broken. */
    fun scrub(
        input: InputStream,
        target: File,
        format: Format,
    ): Boolean =
        try {
            val source = DataInputStream(input.buffered())
            val ok =
                DataOutputStream(BufferedOutputStream(target.outputStream())).use { out ->
                    when (format) {
                        Format.JPEG -> jpeg(source, out)
                        Format.PNG -> png(source, out)
                        Format.WEBP -> webp(source, out)
                    }
                }
            if (ok && format == Format.WEBP) fixRiffSize(target)
            ok
        } catch (_: IOException) {
            false
        }

    private fun jpeg(
        input: DataInputStream,
        out: DataOutputStream,
    ): Boolean {
        if (input.readUnsignedShort() != SOI) return false
        out.writeShort(SOI)
        var marker = nextMarker(input) ?: return false
        while (true) {
            if (marker == EOI) {
                // Anything after the picture (a motion photo's video, other pictures) is left out.
                out.write(0xFF)
                out.write(EOI and 0xFF)
                return true
            }
            if (marker == TEM || marker in RST0..RST7) {
                out.write(0xFF)
                out.write(marker)
                marker = nextMarker(input) ?: return false
                continue
            }
            val length = input.readUnsignedShort()
            if (length < 2) return false
            val payload = ByteArray(length - 2).also { input.readFully(it) }
            kept(marker, payload)?.let {
                out.write(0xFF)
                out.write(marker)
                out.writeShort(it.size + 2)
                out.write(it)
            }
            marker = (if (marker == SOS) copyScan(input, out) else nextMarker(input)) ?: return false
        }
    }

    /** The block to write, or null to leave it out. */
    private fun kept(
        marker: Int,
        payload: ByteArray,
    ): ByteArray? =
        when (marker) {
            // JFIF without its small picture; the JFXX extension only holds such a picture.
            APP0 ->
                if (payload.startsWith("JFIF\u0000") && payload.size >= JFIF_SIZE) {
                    payload.copyOf(JFIF_SIZE).also {
                        it[JFIF_SIZE - 2] = 0
                        it[JFIF_SIZE - 1] = 0
                    }
                } else {
                    null
                }
            // EXIF stays for ExifInterface to clean: it holds the turn of the photo.
            APP1 -> payload.takeIf { it.startsWith("Exif\u0000\u0000") }
            APP2 -> payload.takeIf { it.startsWith("ICC_PROFILE\u0000") }
            APP14 -> payload.takeIf { it.startsWith("Adobe") }
            in APP0..APP15, COM -> null
            else -> payload
        }

    /** The next marker code after 0xFF (and fill bytes), or null when the file is broken. */
    private fun nextMarker(input: InputStream): Int? {
        if (input.read() != 0xFF) return null
        var code = input.read()
        while (code == 0xFF) code = input.read()
        return code.takeIf { it > 0 }
    }

    /** Copies picture data after SOS; returns the marker that ends it. */
    private fun copyScan(
        input: InputStream,
        out: OutputStream,
    ): Int? {
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b != 0xFF) {
                out.write(b)
                continue
            }
            var code = input.read()
            while (code == 0xFF) code = input.read()
            if (code < 0) return null
            if (code == 0 || code in RST0..RST7) {
                out.write(0xFF)
                out.write(code)
                continue
            }
            return code
        }
    }

    private fun png(
        input: DataInputStream,
        out: DataOutputStream,
    ): Boolean {
        val signature = ByteArray(PNG_SIGNATURE.size).also { input.readFully(it) }
        if (!signature.contentEquals(PNG_SIGNATURE)) return false
        out.write(signature)
        while (true) {
            val length = input.readInt()
            if (length < 0) return false
            val type = ByteArray(4).also { input.readFully(it) }
            val name = String(type, Charsets.ISO_8859_1)
            val keep = name in PNG_KEEP
            if (keep) {
                out.writeInt(length)
                out.write(type)
            }
            copy(input, out.takeIf { keep }, length + CRC_SIZE.toLong())
            // Anything after the end chunk is left out.
            if (name == "IEND") return true
        }
    }

    private fun webp(
        input: DataInputStream,
        out: DataOutputStream,
    ): Boolean {
        val header = ByteArray(RIFF_HEADER).also { input.readFully(it) }
        var left = littleEndian(header, 4) - 4
        out.write(header)
        while (left > 0) {
            val chunk = ByteArray(CHUNK_HEADER).also { input.readFully(it) }
            val name = String(chunk, 0, 4, Charsets.ISO_8859_1)
            val size = littleEndian(chunk, 4)
            val padded = size + (size and 1)
            left -= CHUNK_HEADER + padded
            if (left < 0 || (name == "VP8X" && size > VP8X_MAX)) return false
            when (name) {
                "VP8X" -> {
                    val data = ByteArray(padded.toInt()).also { input.readFully(it) }
                    // Say there is no EXIF and no XMP any more.
                    if (data.isNotEmpty()) data[0] = (data[0].toInt() and (VP8X_EXIF or VP8X_XMP).inv()).toByte()
                    out.write(chunk)
                    out.write(data)
                }
                in WEBP_KEEP -> {
                    out.write(chunk)
                    copy(input, out, padded)
                }
                else -> copy(input, null, padded)
            }
        }
        return true
    }

    private fun fixRiffSize(file: File) =
        RandomAccessFile(file, "rw").use { f ->
            val size = f.length() - RIFF_SIZE_FIELD_END
            f.seek(4)
            f.write(ByteArray(4) { ((size shr (8 * it)) and 0xFF).toByte() })
        }

    /** Copies [count] bytes, or skips them when [out] is null. */
    private fun copy(
        input: InputStream,
        out: OutputStream?,
        count: Long,
    ) {
        val buffer = ByteArray(BUFFER)
        var left = count
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, BUFFER.toLong()).toInt())
            if (n < 0) throw java.io.EOFException()
            out?.write(buffer, 0, n)
            left -= n
        }
    }

    private fun littleEndian(
        bytes: ByteArray,
        offset: Int,
    ): Long = (0 until 4).sumOf { (bytes[offset + it].toLong() and 0xFF) shl (8 * it) }

    private fun ByteArray.startsWith(text: String) =
        size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }

    private const val HEAD = 12
    private const val SOI = 0xFFD8
    private const val EOI = 0xD9
    private const val SOS = 0xDA
    private const val TEM = 0x01
    private const val RST0 = 0xD0
    private const val RST7 = 0xD7
    private const val APP0 = 0xE0
    private const val APP1 = 0xE1
    private const val APP2 = 0xE2
    private const val APP14 = 0xEE
    private const val APP15 = 0xEF
    private const val COM = 0xFE
    private const val JFIF_SIZE = 14
    private const val CRC_SIZE = 4
    private const val RIFF_HEADER = 12
    private const val CHUNK_HEADER = 8
    private const val RIFF_SIZE_FIELD_END = 8
    private const val VP8X_EXIF = 0x08
    private const val VP8X_XMP = 0x04
    private const val VP8X_MAX = 64
    private const val BUFFER = 64 * 1024
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val PNG_KEEP =
        setOf(
            "IHDR",
            "PLTE",
            "IDAT",
            "IEND",
            "tRNS",
            "gAMA",
            "cHRM",
            "sRGB",
            "iCCP",
            "sBIT",
            "bKGD",
            "pHYs",
            "acTL",
            "fcTL",
            "fdAT",
            "cICP",
            "mDCV",
            "cLLI",
        )
    private val WEBP_KEEP = setOf("VP8 ", "VP8L", "ALPH", "ANIM", "ANMF", "ICCP")
}
