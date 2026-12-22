package eu.lelaps.core.data.community

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.NumberList
import eu.lelaps.core.data.net.bytesAtMost
import eu.lelaps.core.data.rules.DailyUpdater
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.rules.EnvelopeVerifier
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * "Protect the community" settings, set by the app from its build settings (Phase 19a).
 * The feature stays off until the server exists and Play Integrity is set up (or a local test build).
 */
data class CommunityConfig(
    val baseUrl: String,
    val cloudProjectNumber: Long,
    val localTest: Boolean,
) {
    val enabled: Boolean get() = baseUrl.isNotBlank() && (localTest || cloudProjectNumber > 0)
}

/** Downloads one list file. Success(null) = the server has no such list (HTTP 404). */
fun interface SharedListSource {
    suspend fun fetch(name: String): Outcome<ByteArray?>
}

/**
 * Shared number lists kept on the phone: the phone's country list (e.g. numbers-30.bin) and its
 * "calls from abroad" list. Incoming calls are checked here, offline; numbers are never sent anywhere.
 */
class SharedNumbers(
    private val dir: File,
    private val source: SharedListSource,
    private val verifier: EnvelopeVerifier,
) {
    @Volatile
    private var lists: Map<String, NumberList>? = null

    fun find(e164: String): ListEntry? = loaded().values.firstNotNullOfOrNull { it.find(e164) }

    /** Returns false on a temporary problem (the daily worker retries); the old lists stay in use. */
    private val updating = Mutex()

    suspend fun update(names: List<String>): Boolean = updating.withLock { updateLocked(names) }

    private suspend fun updateLocked(names: List<String>): Boolean {
        val current = loaded().toMutableMap()
        var ok = true
        names.forEach { name ->
            when (val r = source.fetch(name)) {
                is Outcome.Failure -> {
                    Log.w(TAG, "shared list download failed: ${r.error.javaClass.simpleName}")
                    ok = false
                }
                is Outcome.Success -> {
                    val bytes = r.value
                    if (bytes == null) {
                        File(dir, name).delete()
                        current.remove(name)
                    } else {
                        when (val l = read(bytes)) {
                            is Outcome.Failure -> {
                                Log.w(TAG, "shared list refused: ${l.error.message}")
                                ok = false
                            }
                            is Outcome.Success -> {
                                val old = current[name]
                                if (old == null || l.value.version >= old.version) {
                                    save(name, bytes)
                                    current[name] = l.value
                                }
                            }
                        }
                    }
                }
            }
        }
        lists = current
        return ok
    }

    private fun loaded(): Map<String, NumberList> =
        lists ?: synchronized(this) {
            lists ?: dir
                .listFiles { f -> f.name.startsWith("numbers-") && f.name.endsWith(".bin") }
                .orEmpty()
                .mapNotNull { f -> read(f.readBytes()).getOrNull()?.let { f.name to it } }
                .toMap()
                .also { lists = it }
        }

    private fun read(bytes: ByteArray): Outcome<NumberList> =
        when (val v = verifier.verify(bytes)) {
            is Outcome.Success -> NumberList.parse(v.value)
            is Outcome.Failure -> v
        }

    private fun save(
        name: String,
        bytes: ByteArray,
    ) {
        dir.mkdirs()
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(File(dir, name))) {
            File(dir, name).delete()
            tmp.renameTo(File(dir, name))
        }
    }

    companion object {
        private const val TAG = "SharedNumbers"

        /** The phone's two lists, from its country calling code ("+30") and country ("GR"). */
        fun names(
            callingCode: String?,
            country: String?,
        ): List<String> {
            val code = callingCode?.removePrefix("+")?.toIntOrNull() ?: return emptyList()
            val region = country?.takeIf { it.length == 2 } ?: return emptyList()
            return listOf(NumberList.nationalFile(code), NumberList.abroadFile(region))
        }
    }
}

/** Downloads lists from the Lelaps server: GET <base>data/numbers/<name>. */
class HttpSharedListSource(
    private val client: OkHttpClient,
    private val config: CommunityConfig,
    private val maxBytes: Long = MAX_BYTES,
) : SharedListSource {
    override suspend fun fetch(name: String): Outcome<ByteArray?> =
        try {
            client.newCall(Request.Builder().url(config.baseUrl + "data/numbers/" + name).build()).execute().use { r ->
                when {
                    r.code == HTTP_NOT_FOUND -> Outcome.Success(null)
                    !r.isSuccessful -> Outcome.Failure(AppError.Network("HTTP ${r.code}"))
                    // Security check L7: also without a declared size, at most maxBytes are read.
                    else ->
                        r.body.bytesAtMost(maxBytes)?.let { Outcome.Success(it) }
                            ?: Outcome.Failure(AppError.Invalid("list too large"))
                }
            }
        } catch (e: IOException) {
            Outcome.Failure(AppError.Network("shared list download", e))
        } catch (e: IllegalArgumentException) {
            Outcome.Failure(AppError.Invalid("bad URL", e))
        }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val MAX_BYTES = 20L * 1024 * 1024
    }
}

/** Daily download of the phone's shared lists (only when the feature is set up). */
class SharedNumbersUpdater(
    private val shared: SharedNumbers,
    private val rules: RulesProvider,
    private val config: CommunityConfig,
) : DailyUpdater {
    override val name = "shared-numbers"

    override suspend fun update(): Boolean {
        if (!config.enabled) return true
        val r = rules.current()
        return shared.update(SharedNumbers.names(r.callingCode, r.country))
    }
}
