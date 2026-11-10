package eu.lelaps.core.data.lists

import android.content.Context
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.rules.DailyUpdater
import eu.lelaps.core.data.rules.DataEndpoints
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.lists.BloomFile
import eu.lelaps.core.lists.DomainMatcher
import eu.lelaps.core.lists.DomainSet
import eu.lelaps.core.lists.HashSetFile
import eu.lelaps.core.lists.ListDiff
import eu.lelaps.core.lists.ListKind
import eu.lelaps.core.lists.ListParser
import eu.lelaps.core.lists.asDomainSet
import eu.lelaps.core.rules.TrustedKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Loaded lists. Swapped as a whole after an update. */
data class ListSnapshot(
    val threats: DomainSet = DomainSet.EMPTY,
    val trackers: DomainSet = DomainSet.EMPTY,
    val shorteners: DomainSet = DomainSet.EMPTY,
    val newDomains: DomainSet = DomainSet.EMPTY,
    val custom: DomainSet = DomainSet.EMPTY,
    val threatsVersion: Long = 0,
    val threatsCount: Int = 0,
    val customCount: Int = 0,
)

@Serializable
private data class Manifest(
    val version: Long,
    val files: List<Entry>,
) {
    @Serializable
    data class Entry(
        val name: String,
        val format: String,
        val version: Long,
        val sha256: String,
        val size: Long,
        val diffs: List<Diff> = emptyList(),
    )

    @Serializable
    data class Diff(
        val fromVersion: Long,
        val name: String,
        val sha256: String,
    )
}

/**
 * Keeps blocklists on the phone (filesDir/lists), loads them memory-mapped and updates them daily.
 * Order: downloaded full list, else built-in list from app assets.
 */
class ListStore(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val dir = File(context.filesDir, "lists")
    private val mutex = Mutex()
    private val state = MutableStateFlow(ListSnapshot())
    val snapshot: StateFlow<ListSnapshot> = state.asStateFlow()

    /** Builds the matcher for the current lists and settings. */
    fun matcher(s: AppSettings): DomainMatcher {
        val snap = state.value
        return DomainMatcher(
            threats = snap.threats,
            trackers = snap.trackers,
            custom = snap.custom,
            ownBlocked = DomainSet.of(s.ownBlockedDomains),
            ownAllowed = DomainSet.of(s.ownAllowedDomains),
            blockTrackers = s.blockTrackers,
        )
    }

    suspend fun load(): ListSnapshot =
        withContext(dispatchers.io) {
            mutex.withLock {
                dir.mkdirs()
                val threatsFile = File(dir, THREATS).takeIf { it.isFile } ?: builtIn(THREATS_MEDIUM)
                val threats = threatsFile?.let(::openSet)
                val snap =
                    ListSnapshot(
                        threats = threats?.asDomainSet() ?: DomainSet.EMPTY,
                        trackers =
                            (
                                File(dir, TRACKERS).takeIf {
                                    it.isFile
                                } ?: builtIn(TRACKERS)
                            )?.let(::openSet)?.asDomainSet()
                                ?: DomainSet.EMPTY,
                        shorteners =
                            (File(dir, SHORTENERS).takeIf { it.isFile } ?: builtIn(SHORTENERS))
                                ?.let(::openSet)
                                ?.asDomainSet() ?: DomainSet.EMPTY,
                        newDomains =
                            File(dir, NRD).takeIf { it.isFile }?.let(::openBloom)?.asDomainSet() ?: DomainSet.EMPTY,
                        custom =
                            File(dir, CUSTOM).takeIf { it.isFile }?.let(::openSet)?.asDomainSet() ?: DomainSet.EMPTY,
                        threatsVersion = threats?.version ?: 0,
                        threatsCount = threats?.count ?: 0,
                        customCount = File(dir, CUSTOM).takeIf { it.isFile }?.let(::openSet)?.count ?: 0,
                    )
                state.value = snap
                snap
            }
        }

    /** Copies a built-in list from assets once (mmap needs a real file). */
    private fun builtIn(name: String): File? {
        val target = File(dir, "builtin-$name")
        if (!target.isFile) {
            try {
                context.assets.open("lists/$name").use { input -> target.outputStream().use { input.copyTo(it) } }
            } catch (e: IOException) {
                Log.w(TAG, "no built-in $name", e)
                return null
            }
        }
        return target
    }

    private fun openSet(file: File): HashSetFile? =
        try {
            HashSetFile.open(file)
        } catch (e: IOException) {
            Log.w(TAG, "bad list ${file.name}", e)
            null
        }

    private fun openBloom(file: File): BloomFile? =
        try {
            BloomFile.open(file)
        } catch (e: IOException) {
            Log.w(TAG, "bad bloom ${file.name}", e)
            null
        }

    /** Daily update: signed manifest → diffs or full files → SHA-256 check → atomic swap. */
    suspend fun update(baseUrl: String = DataEndpoints.BASE_URL + "lists/"): Boolean =
        withContext(dispatchers.io) {
            val manifestBytes = download(baseUrl + "manifest.pack") ?: return@withContext false
            val payload =
                TrustedKeys.verifier().verify(manifestBytes).getOrNull() ?: return@withContext false.also {
                    Log.w(TAG, "manifest signature invalid")
                }
            val manifest = json.decodeFromString(Manifest.serializer(), payload.decodeToString())
            var ok = true
            for (entry in manifest.files.filter { it.name in WANTED }) {
                if (!updateFile(baseUrl, entry)) ok = false
            }
            updateCustom()
            load()
            ok
        }

    private fun updateFile(
        baseUrl: String,
        entry: Manifest.Entry,
    ): Boolean {
        val target = File(dir, entry.name)
        if (target.isFile && sha256(target) == entry.sha256) return true
        // Try a diff first for hash sets.
        if (entry.format == "hashset" && target.isFile) {
            val current = openSet(target)
            val diff = current?.let { c -> entry.diffs.firstOrNull { it.fromVersion == c.version } }
            if (current != null && diff != null) {
                val bytes = download(baseUrl + diff.name)
                if (bytes != null && sha256(bytes) == diff.sha256) {
                    val merged = ListDiff.decode(bytes).apply(current)
                    val tmp = File(dir, entry.name + ".tmp")
                    HashSetFile.write(tmp, current.kind, entry.version, merged)
                    if (sha256(tmp) == entry.sha256 && tmp.renameTo(target)) return true
                    tmp.delete()
                }
            }
        }
        val bytes = download(baseUrl + entry.name) ?: return false
        if (sha256(bytes) != entry.sha256) {
            Log.w(TAG, "checksum mismatch for ${entry.name}")
            return false
        }
        val tmp = File(dir, entry.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            return tmp.renameTo(target)
        }
        return true
    }

    /** Custom list URLs from advanced settings → one local CUSTOM list (development-steps 3.14). */
    suspend fun updateCustom(): Int =
        withContext(dispatchers.io) {
            val urls = settings.current().customLists.filter { it.enabled }.map { it.url }
            val file = File(dir, CUSTOM)
            if (urls.isEmpty()) {
                file.delete()
                return@withContext 0
            }
            val blocked = HashSet<String>()
            val allowed = HashSet<String>()
            for (url in urls) {
                val text = download(url)?.decodeToString() ?: continue
                val parsed = ListParser.parse(text.lineSequence().take(MAX_CUSTOM_LINES))
                blocked += parsed.blocked
                allowed += parsed.allowed
            }
            blocked -= allowed
            val tmp = File(dir, "$CUSTOM.tmp")
            HashSetFile.write(tmp, ListKind.CUSTOM, System.currentTimeMillis(), HashSetFile.hashesOf(blocked))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            blocked.size
        }

    private fun download(url: String): ByteArray? =
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.isSuccessful) r.body.bytes() else null.also { Log.w(TAG, "HTTP ${r.code} for list") }
            }
        } catch (e: IOException) {
            Log.w(TAG, "list download failed", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "bad list URL", e)
            null
        }

    companion object {
        private const val TAG = "ListStore"
        const val THREATS = "threats.bin"
        const val THREATS_MEDIUM = "threats-medium.bin"
        const val TRACKERS = "trackers.bin"
        const val SHORTENERS = "shorteners.bin"
        const val NRD = "nrd.bloom"
        const val CUSTOM = "custom.bin"
        private val WANTED = setOf(THREATS, TRACKERS, SHORTENERS, NRD)
        private const val MAX_CUSTOM_LINES = 2_000_000
        private val json = Json { ignoreUnknownKeys = true }

        fun sha256(file: File): String = sha256(file.readBytes())

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

class ListUpdater(
    private val store: ListStore,
) : DailyUpdater {
    override val name = "lists"

    override suspend fun update(): Boolean = store.update()
}
