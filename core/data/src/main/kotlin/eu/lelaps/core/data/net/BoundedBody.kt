package eu.lelaps.core.data.net

import okhttp3.ResponseBody
import java.io.IOException

/**
 * The body's bytes, or null when it is bigger than [maxBytes] (security check L7: a bad or broken server cannot fill
 * the phone's memory). A declared size is checked first; without one, at most [maxBytes] + 1 bytes are read.
 *
 * @throws IOException when the download fails.
 */
internal fun ResponseBody.bytesAtMost(maxBytes: Long): ByteArray? {
    if (maxBytes !in 0 until Long.MAX_VALUE || contentLength() > maxBytes) return null
    val source = source()
    if (source.request(maxBytes + 1)) return null
    return source.buffer.readByteArray()
}
