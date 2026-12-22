package eu.lelaps.core.data.rules

import android.content.Context
import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.country.CallingCodes
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.net.bytesAtMost
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.rules.BuiltInPacks
import eu.lelaps.core.rules.GlobalPack
import eu.lelaps.core.rules.PackRepository
import eu.lelaps.core.rules.PackSource
import eu.lelaps.core.rules.PackStore
import eu.lelaps.core.rules.RegionPack
import eu.lelaps.core.rules.TrackerCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Static server for packs and lists (plan §7). No user data is sent; only the file name. */
object DataEndpoints {
    /** Points to GitHub Pages via the lelaps.eu domain (see development-steps §0). */
    const val BASE_URL = "https://lelaps.eu/data/"
}

/** Current rules for the phone's country. */
data class Rules(
    val country: String,
    val region: RegionPack?,
    val global: GlobalPack?,
) {
    /** The phone's calling code, e.g. "+30". From the pack, else from the country (countries without a pack). */
    val callingCode: String? get() = region?.callingCode ?: CallingCodes.of(country)
}

class AssetBuiltInPacks(
    private val context: Context,
) : BuiltInPacks {
    override fun read(name: String): ByteArray? =
        try {
            context.assets.open("packs/$name").use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
}

class FilePackStore(
    private val dir: File,
) : PackStore {
    override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.isFile }?.readBytes()

    override fun write(
        name: String,
        bytes: ByteArray,
    ) {
        dir.mkdirs()
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(File(dir, name))) {
            File(dir, name).writeBytes(bytes)
            tmp.delete()
        }
    }
}

class HttpPackSource(
    private val client: OkHttpClient,
    private val baseUrl: String = DataEndpoints.BASE_URL,
    private val maxBytes: Long = MAX_PACK_BYTES,
) : PackSource {
    override suspend fun fetch(name: String): Outcome<ByteArray> =
        try {
            client.newCall(Request.Builder().url(baseUrl + "packs/" + name).build()).execute().use { response ->
                if (!response.isSuccessful) {
                    Outcome.Failure(AppError.Network("HTTP ${response.code}"))
                } else {
                    response.body.bytesAtMost(maxBytes)?.let { Outcome.Success(it) }
                        ?: Outcome.Failure(AppError.Invalid("pack too large"))
                }
            }
        } catch (e: IOException) {
            Outcome.Failure(AppError.Network(e.message ?: "network error", e))
        }

    companion object {
        /** Packs are about 25 KB; a far bigger answer is refused unread (security check L7). */
        const val MAX_PACK_BYTES = 8L * 1024 * 1024
    }
}

/** Holds the current packs and refreshes them. */
class RulesProvider(
    private val repository: PackRepository,
    private val countryDetector: CountryDetector,
    private val settings: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val state = MutableStateFlow<Rules?>(null)
    val rules: StateFlow<Rules?> = state.asStateFlow()

    /** Loads packs from cache or built-in files. Fast; call at app start. */
    suspend fun load(): Rules =
        withContext(dispatchers.io) {
            val country = countryDetector.country(settings.current().countryOverride)
            val region = repository.region(country).onError("region")
            val global = repository.global().onError("global")
            Rules(country, region, global).also { state.value = it }
        }

    /** Downloads newer packs. Returns true if anything changed. */
    suspend fun refresh(): Boolean =
        withContext(dispatchers.io) {
            val country = countryDetector.country(settings.current().countryOverride)
            val changed =
                listOf(repository.updateRegion(country), repository.updateGlobal()).count {
                    it.getOrNull() is PackRepository.UpdateResult.Updated
                }
            if (changed > 0) load()
            changed > 0
        }

    /**
     * Current rules for the country the phone is in now. Reloads when the user picks another country in Settings
     * or a new SIM is used, so the change applies without restarting the app.
     */
    suspend fun current(): Rules {
        val country = countryDetector.country(settings.current().countryOverride)
        return state.value?.takeIf { it.country == country } ?: load()
    }

    /** When the user picks another country, loads it now and downloads its pack (no wait for the daily update). */
    fun followCountry(scope: CoroutineScope): Job =
        scope.launch {
            settings.settings
                .map { it.countryOverride }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    load()
                    refresh()
                }
        }

    /** Tracker companies from the global pack (the built-in pack until an update arrives). */
    suspend fun trackers(): TrackerCatalog = TrackerCatalog(current().global?.trackerCompanies.orEmpty())

    private fun <T> Outcome<T>.onError(what: String): T? {
        errorOrNull()?.let { Log.error("Rules/$what", it) }
        return getOrNull()
    }

    companion object {
        fun create(
            context: Context,
            client: OkHttpClient,
            countryDetector: CountryDetector,
            settings: SettingsRepository,
            dispatchers: DispatcherProvider,
            keyTrust: KeyTrust,
        ) = RulesProvider(
            PackRepository(
                store = FilePackStore(File(context.filesDir, "packs")),
                source = HttpPackSource(client),
                builtIn = AssetBuiltInPacks(context),
                verifier = keyTrust.data(),
            ),
            countryDetector,
            settings,
            dispatchers,
        )
    }
}
