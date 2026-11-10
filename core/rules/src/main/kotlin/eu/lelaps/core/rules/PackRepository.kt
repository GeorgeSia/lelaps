package eu.lelaps.core.rules

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.flatMap
import kotlinx.serialization.KSerializer

/** Where signed pack files are cached on the phone. */
interface PackStore {
    fun read(name: String): ByteArray?

    fun write(
        name: String,
        bytes: ByteArray,
    )
}

/** Where new signed pack files come from (static server). */
fun interface PackSource {
    suspend fun fetch(name: String): Outcome<ByteArray>
}

/** Packs shipped inside the app (fallback when nothing is cached). */
fun interface BuiltInPacks {
    fun read(name: String): ByteArray?
}

object PackNames {
    const val GLOBAL = "global.pack"

    fun region(country: String) = "region-${country.lowercase()}.pack"
}

/**
 * Loads and updates signed packs. Order: cached file, then built-in file.
 * Every file is signature-checked. A downloaded pack must have a higher version than the current one.
 */
class PackRepository(
    private val store: PackStore,
    private val source: PackSource,
    private val builtIn: BuiltInPacks,
    private val verifier: EnvelopeVerifier,
) {
    fun region(country: String): Outcome<RegionPack> = load(PackNames.region(country), RegionPack.serializer())

    fun global(): Outcome<GlobalPack> = load(PackNames.GLOBAL, GlobalPack.serializer())

    suspend fun updateRegion(country: String): Outcome<UpdateResult> =
        update(PackNames.region(country), RegionPack.serializer()) { it.version }

    suspend fun updateGlobal(): Outcome<UpdateResult> = update(PackNames.GLOBAL, GlobalPack.serializer()) { it.version }

    private fun <T> load(
        name: String,
        serializer: KSerializer<T>,
    ): Outcome<T> {
        store.read(name)?.let { cached ->
            val result = decode(cached, serializer)
            if (result.isSuccess) return result
            Log.w(TAG, "cached $name invalid, using built-in")
        }
        val bundled = builtIn.read(name) ?: return Outcome.Failure(AppError.NotFound("no pack $name"))
        return decode(bundled, serializer)
    }

    private suspend fun <T> update(
        name: String,
        serializer: KSerializer<T>,
        version: (T) -> Long,
    ): Outcome<UpdateResult> {
        val currentVersion = load(name, serializer).getOrNull()?.let(version) ?: 0L
        return source.fetch(name).flatMap { bytes ->
            decode(bytes, serializer).flatMap { pack ->
                val newVersion = version(pack)
                if (newVersion <= currentVersion) {
                    Outcome.Success(UpdateResult.NoChange(currentVersion))
                } else {
                    store.write(name, bytes)
                    Outcome.Success(UpdateResult.Updated(currentVersion, newVersion))
                }
            }
        }
    }

    private fun <T> decode(
        envelope: ByteArray,
        serializer: KSerializer<T>,
    ): Outcome<T> =
        verifier.verify(envelope).flatMap { payload ->
            try {
                val value = PackJson.decodeFromString(serializer, payload.decodeToString())
                Outcome.Success(value)
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Outcome.Failure(AppError.Parse("pack not readable", e))
            }
        }

    sealed interface UpdateResult {
        data class Updated(
            val from: Long,
            val to: Long,
        ) : UpdateResult

        data class NoChange(
            val version: Long,
        ) : UpdateResult
    }

    private companion object {
        const val TAG = "PackRepository"
    }
}

/** JSON helpers for tools and tests. */
object PackCodec {
    fun encodeRegion(
        pack: RegionPack,
    ): ByteArray = PackJson.encodeToString(RegionPack.serializer(), pack).encodeToByteArray()

    fun encodeGlobal(pack: GlobalPack): ByteArray =
        PackJson.encodeToString(
            GlobalPack.serializer(),
            pack,
        ).encodeToByteArray()

    fun decodeRegion(bytes: ByteArray): RegionPack =
        PackJson.decodeFromString(
            RegionPack.serializer(),
            bytes.decodeToString(),
        )

    fun decodeGlobal(bytes: ByteArray): GlobalPack =
        PackJson.decodeFromString(
            GlobalPack.serializer(),
            bytes.decodeToString(),
        )
}
