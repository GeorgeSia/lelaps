package eu.lelaps.core.data.lists

import android.content.Context
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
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
import eu.lelaps.core.rules.EnvelopeVerifier
import eu.lelaps.core.text.TextModel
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
    /** Message text model (Phase 22): newest of downloaded and built-in; null if neither can be read. */
    val textModel: TextModel? = null,
    /** Known servers of paid spyware (Phase 32). */
    val spyware: DomainSet = DomainSet.EMPTY,
    /** Paid spyware apps, [eu.lelaps.core.lists.AppKeys] entries (Phase 32). */
    val spywareApps: DomainSet = DomainSet.EMPTY,
    /** Stalkerware apps, [eu.lelaps.core.lists.AppKeys] entries (Phase 32). */
    val stalkerwareApps: DomainSet = DomainSet.EMPTY,
    /** Changes when an app list changes, so installed apps are checked again (Phase 32). */
    val appListsVersion: Long = 0,
    /**
     * How fresh the lists are (security check L2): the newest of the last complete update and the threat list,
     * as `yyyyMMddHH`. It stays old while downloads fail.
     */
    val updatedVersion: Long = 0,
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
    private val verifier: EnvelopeVerifier,
) {
    private val dir = File(context.filesDir, "lists")
    private val mutex = Mutex()
    private val state = MutableStateFlow(ListSnapshot())
    val snapshot: StateFlow<ListSnapshot> = state.asStateFlow()

    /** Builds the matcher for the current lists and settings. */
    fun matcher(
        s: AppSettings,
        now: Long = System.currentTimeMillis(),
    ): DomainMatcher {
        val snap = state.value
        return DomainMatcher(
            threats = snap.threats,
            trackers = snap.trackers,
            custom = snap.custom,
            ownBlocked = DomainSet.of(s.ownBlockedDomains),
            ownAllowed = DomainSet.of(s.ownAllowedDomains),
            held = DomainSet.of(s.heldNow(now)),
            blockTrackers = s.blockTrackers,
            spyware = snap.spyware,
        )
    }

    suspend fun load(): ListSnapshot =
        withContext(dispatchers.io) {
            mutex.withLock {
                dir.mkdirs()
                val threatsFile = File(dir, THREATS).takeIf { it.isFile } ?: builtIn(THREATS_MEDIUM)
                val threats = threatsFile?.let(::openSet)
                val spyware = downloadedOrBuiltIn(SPYWARE, ListKind.SPYWARE)
                val spywareApps = downloadedOrBuiltIn(SPYWARE_APPS, ListKind.SPYWARE_APPS)
                val stalkerwareApps = downloadedOrBuiltIn(STALKERWARE_APPS, ListKind.STALKERWARE_APPS)
                val textModel =
                    TextModel.newest(
                        File(dir, TEXT_MODEL).takeIf { it.isFile }?.let(::openModel),
                        builtIn(TEXT_MODEL)?.let(::openModel),
                    )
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
                        textModel = textModel,
                        spyware = spyware?.asDomainSet() ?: DomainSet.EMPTY,
                        spywareApps = spywareApps?.asDomainSet() ?: DomainSet.EMPTY,
                        stalkerwareApps = stalkerwareApps?.asDomainSet() ?: DomainSet.EMPTY,
                        appListsVersion = (spywareApps?.version ?: 0) * 31 + (stalkerwareApps?.version ?: 0),
                        updatedVersion = maxOf(lastManifestVersion(), threats?.version ?: 0),
                    )
                state.value = snap
                snap
            }
        }

    /**
     * Phase 32 lists: the downloaded file, or the built-in copy until the first download. A file of another kind is
     * refused, so a mix-up can never turn a list of apps into a list of servers.
     */
    private fun downloadedOrBuiltIn(
        name: String,
        kind: ListKind,
    ): HashSetFile? {
        val downloaded = File(dir, name).takeIf { it.isFile }?.let(::openSet)?.takeIf { it.kind == kind }
        return downloaded ?: builtIn(name)?.let(::openSet)?.takeIf { it.kind == kind }
    }

    /** The manifest of the last update where every file arrived; 0 before the first one. */
    private fun lastManifestVersion(): Long =
        File(dir, MANIFEST_VERSION).takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() ?: 0L

    /** Copies a built-in list from assets once (mmap needs a real file). */
    private fun builtIn(name: String): File? {
        val stamp =
            try {
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                0L
            }
        val target = File(dir, "builtin-$stamp-$name")
        if (!target.isFile) {
            dir.listFiles { f -> f.name.startsWith("builtin-") && f.name.endsWith("-$name") }?.forEach { it.delete() }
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

    private fun openModel(file: File): TextModel? =
        when (val m = TextModel.decode(file.readBytes())) {
            is Outcome.Success -> m.value
            is Outcome.Failure -> null.also { Log.w(TAG, "bad text model ${file.name}: ${m.error.message}") }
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
                verifier.verify(manifestBytes).getOrNull() ?: return@withContext false.also {
                    Log.w(TAG, "manifest signature invalid")
                }
            val manifest =
                try {
                    json.decodeFromString(Manifest.serializer(), payload.decodeToString())
                } catch (e: kotlinx.serialization.SerializationException) {
                    Log.w(TAG, "manifest not readable", e)
                    return@withContext false
                }
            // Never accept an older manifest than the last one (replay / downgrade of the threat list).
            val versionFile = File(dir, MANIFEST_VERSION)
            val lastVersion = lastManifestVersion()
            if (manifest.version < lastVersion) {
                Log.w(TAG, "older manifest rejected")
                return@withContext false
            }
            var ok = true
            for (entry in manifest.files.filter { it.name in WANTED }) {
                val done =
                    try {
                        updateFile(baseUrl, entry)
                    } catch (e: IOException) {
                        Log.w(TAG, "update of ${entry.name} failed", e)
                        false
                    }
                if (!done) ok = false
            }
            if (ok) versionFile.writeText(manifest.version.toString())
            try {
                updateCustom()
            } catch (e: IOException) {
                Log.w(TAG, "custom lists failed", e)
            }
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
                val bytes = download(baseUrl + diff.name, MAX_LIST_BYTES)
                if (bytes != null && sha256(bytes) == diff.sha256) {
                    val merged = ListDiff.decode(bytes).apply(current)
                    val tmp = File(dir, entry.name + ".tmp")
                    HashSetFile.write(tmp, current.kind, entry.version, merged)
                    if (sha256(tmp) == entry.sha256 && tmp.renameTo(target)) return true
                    tmp.delete()
                }
            }
        }
        if (entry.size > MAX_LIST_BYTES) return false
        val bytes = download(baseUrl + entry.name, entry.size + 1) ?: return false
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
                val text = download(url, MAX_CUSTOM_BYTES)?.decodeToString() ?: continue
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

    /** Downloads at most [maxBytes]; bigger answers are dropped (a bad host cannot fill memory). */
    private fun download(
        url: String,
        maxBytes: Long = MAX_SMALL_BYTES,
    ): ByteArray? =
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) {
                    Log.w(TAG, "HTTP ${r.code} for list")
                    return@use null
                }
                val declared = r.body.contentLength()
                if (declared > maxBytes) return@use null
                val source = r.body.source()
                if (!source.request(maxBytes + 1).not()) {
                    Log.w(TAG, "download too large")
                    return@use null
                }
                source.buffer.readByteArray()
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
        private const val MANIFEST_VERSION = "manifest.version"
        const val THREATS = "threats.bin"
        const val THREATS_MEDIUM = "threats-medium.bin"
        const val TRACKERS = "trackers.bin"
        const val SHORTENERS = "shorteners.bin"
        const val NRD = "nrd.bloom"
        const val CUSTOM = "custom.bin"
        const val TEXT_MODEL = "text-model.bin"
        const val SPYWARE = "spyware.bin"
        const val SPYWARE_APPS = "spyware-apps.bin"
        const val STALKERWARE_APPS = "stalkerware-apps.bin"
        private val WANTED =
            setOf(THREATS, TRACKERS, SHORTENERS, NRD, TEXT_MODEL, SPYWARE, SPYWARE_APPS, STALKERWARE_APPS)
        private const val MAX_LIST_BYTES = 64L * 1024 * 1024
        private const val MAX_CUSTOM_BYTES = 32L * 1024 * 1024
        private const val MAX_SMALL_BYTES = 1L * 1024 * 1024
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
