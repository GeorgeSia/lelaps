package eu.lelaps.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import eu.lelaps.core.common.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings)
}

class DataStoreSettingsRepository(
    private val store: DataStore<Preferences>,
) : SettingsRepository {
    override val settings: Flow<AppSettings> =
        store.data
            .catch { e ->
                if (e is IOException) {
                    Log.w(TAG, "settings read failed, using defaults", e)
                    emit(emptyPreferences())
                } else {
                    throw e
                }
            }.map { prefs -> decode(prefs[KEY]) }
            .distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val next = transform(decode(prefs[KEY]))
            prefs[KEY] = json.encodeToString(AppSettings.serializer(), next)
        }
    }

    private fun decode(raw: String?): AppSettings {
        if (raw == null) return AppSettings()
        return try {
            json.decodeFromString(AppSettings.serializer(), raw)
        } catch (e: SerializationException) {
            Log.w(TAG, "settings damaged, using defaults", e)
            AppSettings()
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "settings damaged, using defaults", e)
            AppSettings()
        }
    }

    private companion object {
        const val TAG = "Settings"
        val KEY = stringPreferencesKey("settings_v1")
        val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = false
                coerceInputValues = true
            }
    }
}
