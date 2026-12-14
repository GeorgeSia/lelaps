package eu.lelaps.tools.listbuilder

import eu.lelaps.core.rules.PackCodec
import eu.lelaps.core.rules.TrustedKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The signed packs in app assets must match their JSON source and verify with a pinned key. */
class BuiltInPacksTest {
    private val root: File =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    @Test
    fun `built-in region pack verifies and matches source`() {
        val payload =
            TrustedKeys.data(
                allowDevKey = false,
            ).verify(File(root, "app/src/main/assets/packs/region-gr.pack").readBytes())
        assertTrue("signature must verify", payload.isSuccess)
        val source = PackCodec.decodeRegion(File(root, "packs/src/region-gr.json").readBytes())
        assertEquals("run tools/sign-packs.sh", source, PackCodec.decodeRegion(payload.getOrNull()!!))
    }

    @Test
    fun `built-in global pack verifies and matches source`() {
        val payload =
            TrustedKeys.data(
                allowDevKey = false,
            ).verify(File(root, "app/src/main/assets/packs/global.pack").readBytes())
        assertTrue(payload.isSuccess)
        val source = PackCodec.decodeGlobal(File(root, "packs/src/global.json").readBytes())
        assertEquals("run tools/sign-packs.sh", source, PackCodec.decodeGlobal(payload.getOrNull()!!))
    }

    @Test
    fun `every published country pack is built in, verifies and matches source`() {
        // The app works offline from the first start in every country, with the same data the server publishes.
        val name = Regex("region-([a-z]{2})\\.json")
        val sources = File(root, "packs/src").listFiles().orEmpty().filter { name.matches(it.name) }
        assertTrue("country packs", sources.size >= 28)
        val problems =
            sources.mapNotNull { src ->
                val asset = File(root, "app/src/main/assets/packs/${src.name.removeSuffix(".json")}.pack")
                val payload =
                    if (asset.exists()) {
                        TrustedKeys.data(
                            allowDevKey = false,
                        ).verify(asset.readBytes())
                    } else {
                        null
                    }
                when {
                    payload == null -> "${asset.name} missing"
                    !payload.isSuccess -> "${asset.name} does not verify"
                    PackCodec.decodeRegion(src.readBytes()) != PackCodec.decodeRegion(payload.getOrNull()!!) ->
                        "${asset.name} is old: run tools/sign-packs.sh"
                    else -> null
                }
            }
        assertEquals(emptyList<String>(), problems)
    }
}
