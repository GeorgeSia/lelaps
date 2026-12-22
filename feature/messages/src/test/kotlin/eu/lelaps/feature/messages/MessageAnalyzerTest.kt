package eu.lelaps.feature.messages

import eu.lelaps.core.data.lists.ListSnapshot
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.Rules
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.rules.PackCodec
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

class MessageAnalyzerTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val rules = Rules("GR", null, PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes()))

    /** Every site the analyzer contacts. */
    private val contacted = CopyOnWriteArrayList<String>()
    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor { chain ->
                contacted += chain.request().url.host
                Response
                    .Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not found")
                    .body("".toResponseBody())
                    .build()
            }.build()

    private val analyzer =
        MessageAnalyzer(
            mockk<RulesProvider> {
                every { this@mockk.rules } returns MutableStateFlow(this@MessageAnalyzerTest.rules)
                coEvery { current() } returns this@MessageAnalyzerTest.rules
            },
            mockk<ListStore> { every { snapshot } returns MutableStateFlow(ListSnapshot()) },
            mockk<SettingsRepository> { coEvery { current() } returns AppSettings(aiTextCheck = false) },
            mockk(relaxed = true),
            client,
        )

    @Test
    fun `short links are opened only for a check the user asked for`() =
        runTest {
            // Security check M5: one tick in Check made Lelaps open short links of every incoming message,
            // which tells the sender that the number is live and when the message was read.
            val sms = "Το δέμα σας κρατείται, πληρώστε εδώ: https://bit.ly/3xYz12"
            analyzer.analyze(sms, sender = "6912345678")
            assertEquals(emptyList<String>(), contacted.toList())
            analyzer.analyze(sms, allowExpand = true)
            assertEquals(listOf("bit.ly"), contacted.toList())
        }
}
