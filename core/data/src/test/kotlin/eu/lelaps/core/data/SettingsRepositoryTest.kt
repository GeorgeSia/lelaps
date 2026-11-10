package eu.lelaps.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import eu.lelaps.core.data.settings.AppResponse
import eu.lelaps.core.data.settings.CallResponse
import eu.lelaps.core.data.settings.DataStoreSettingsRepository
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.core.data.settings.LinkResponse
import eu.lelaps.core.data.settings.MessageResponse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun TestScope.store() =
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            tmp.newFile("s.preferences_pb").also { it.delete() }
        }

    @Test
    fun `defaults match plan section 5`() =
        runTest(UnconfinedTestDispatcher()) {
            val s = DataStoreSettingsRepository(store()).current()
            assertEquals(CallResponse.SILENCE_AND_NOTIFY, s.responses.knownScamCall)
            assertEquals(CallResponse.NOTIFY, s.responses.suspiciousCall)
            assertEquals(LinkResponse.BLOCK, s.responses.dangerousLink)
            assertEquals(MessageResponse.MARK, s.responses.riskyMessage)
            assertEquals(AppResponse.ALERT_AND_UNINSTALL_GUIDE, s.responses.riskyApp)
            assertEquals(DnsServer.QUAD9, s.dnsServer)
            assertTrue(s.webProtection)
            assertFalse(s.expandShortLinks)
            assertFalse(s.onboardingDone)
        }

    @Test
    fun `update persists changes`() =
        runTest(UnconfinedTestDispatcher()) {
            val repo = DataStoreSettingsRepository(store())
            repo.update {
                it.copy(onboardingDone = true, responses = it.responses.copy(suspiciousCall = CallResponse.BLOCK))
            }
            val s = repo.current()
            assertTrue(s.onboardingDone)
            assertEquals(CallResponse.BLOCK, s.responses.suspiciousCall)
        }

    @Test
    fun `damaged value falls back to defaults`() =
        runTest(UnconfinedTestDispatcher()) {
            val ds = store()
            ds.edit { it[stringPreferencesKey("settings_v1")] = "{not json" }
            assertFalse(DataStoreSettingsRepository(ds).current().onboardingDone)
        }

    @Test
    fun `unknown enum value keeps default`() =
        runTest(UnconfinedTestDispatcher()) {
            val ds = store()
            ds.edit {
                it[stringPreferencesKey("settings_v1")] =
                    """{"onboardingDone":true,"responses":{"suspiciousCall":"NEW"}}"""
            }
            val s = DataStoreSettingsRepository(ds).current()
            assertTrue(s.onboardingDone)
            assertEquals(CallResponse.NOTIFY, s.responses.suspiciousCall)
        }
}
