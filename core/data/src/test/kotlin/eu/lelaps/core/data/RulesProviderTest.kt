package eu.lelaps.core.data

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.data.country.CountryDetector
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.rules.EnvelopeVerifier
import eu.lelaps.core.rules.PackRepository
import eu.lelaps.core.rules.PackStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RulesProviderTest {
    private val dispatcher = StandardTestDispatcher()

    private val dispatchers =
        object : DispatcherProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
        }

    private class FakeSettings(
        start: AppSettings,
    ) : SettingsRepository {
        override val settings = MutableStateFlow(start)

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            settings.value = transform(settings.value)
        }
    }

    private var sim: String? = "GR"

    private val emptyStore =
        object : PackStore {
            override fun read(name: String): ByteArray? = null

            override fun write(
                name: String,
                bytes: ByteArray,
            ) = Unit
        }

    private val fetched = mutableListOf<String>()

    private fun provider(settings: SettingsRepository) =
        RulesProvider(
            PackRepository(
                store = emptyStore,
                source = { name ->
                    fetched += name
                    Outcome.Failure(AppError.Network("offline"))
                },
                builtIn = { null },
                verifier = EnvelopeVerifier(emptyMap()),
            ),
            CountryDetector(simCountry = { sim }, networkCountry = { null }, localeCountry = { null }),
            settings,
            dispatchers,
        )

    @Test
    fun `country chosen in settings applies without restarting the app`() =
        runTest(dispatcher) {
            val settings = FakeSettings(AppSettings(countryOverride = "DE"))
            val rules = provider(settings)
            assertEquals("DE", rules.current().country)

            settings.update { it.copy(countryOverride = "FR") }

            assertEquals("FR", rules.current().country)
        }

    @Test
    fun `choosing a country downloads its pack right away`() =
        runTest(dispatcher) {
            val settings = FakeSettings(AppSettings(countryOverride = "DE"))
            val job = provider(settings).followCountry(backgroundScope)
            runCurrent()
            assertEquals(emptyList<String>(), fetched)

            settings.update { it.copy(countryOverride = "FR") }
            runCurrent()

            assertEquals(true, "region-fr.pack" in fetched)
            job.cancel()
        }

    @Test
    fun `new SIM country applies without restarting the app`() =
        runTest(dispatcher) {
            val rules = provider(FakeSettings(AppSettings()))
            assertEquals("GR", rules.current().country)

            sim = "IT"

            assertEquals("IT", rules.current().country)
        }
}
