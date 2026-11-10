package eu.lelaps.feature.privacy

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/** A tracking SDK, found by its code package (plan F20). Facts about package names only. */
data class TrackerSignature(
    val name: String,
    /** Java package prefixes, e.g. "com.appsflyer". */
    val packages: List<String>,
    val kind: Kind,
) {
    enum class Kind { ANALYTICS, ADS, ATTRIBUTION, CRASH, SESSION_RECORDING, MARKETING }
}

object TrackerSignatures {
    val all: List<TrackerSignature> =
        listOf(
            TrackerSignature(
                "Google Firebase Analytics",
                listOf("com.google.firebase.analytics"),
                TrackerSignature.Kind.ANALYTICS,
            ),
            TrackerSignature(
                "Google Analytics",
                listOf("com.google.android.gms.analytics"),
                TrackerSignature.Kind.ANALYTICS,
            ),
            TrackerSignature(
                "Google Tag Manager",
                listOf("com.google.android.gms.tagmanager"),
                TrackerSignature.Kind.ANALYTICS,
            ),
            TrackerSignature("Google AdMob", listOf("com.google.android.gms.ads"), TrackerSignature.Kind.ADS),
            TrackerSignature(
                "Google Crashlytics",
                listOf("com.google.firebase.crashlytics", "com.crashlytics"),
                TrackerSignature.Kind.CRASH,
            ),
            TrackerSignature("Facebook Analytics", listOf("com.facebook.appevents"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Facebook Ads", listOf("com.facebook.ads"), TrackerSignature.Kind.ADS),
            TrackerSignature("AppsFlyer", listOf("com.appsflyer"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Adjust", listOf("com.adjust.sdk"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Branch", listOf("io.branch"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Kochava", listOf("com.kochava"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Singular", listOf("com.singular.sdk"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Tenjin", listOf("com.tenjin"), TrackerSignature.Kind.ATTRIBUTION),
            TrackerSignature("Mixpanel", listOf("com.mixpanel"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Amplitude", listOf("com.amplitude"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Segment", listOf("com.segment.analytics"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Flurry", listOf("com.flurry"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature(
                "Yandex AppMetrica",
                listOf("com.yandex.metrica", "io.appmetrica"),
                TrackerSignature.Kind.ANALYTICS,
            ),
            TrackerSignature("Huawei Analytics", listOf("com.huawei.hms.analytics"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Heap", listOf("com.heapanalytics"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("mParticle", listOf("com.mparticle"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Localytics", listOf("com.localytics"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature(
                "Microsoft App Center",
                listOf("com.microsoft.appcenter"),
                TrackerSignature.Kind.ANALYTICS,
            ),
            TrackerSignature("New Relic", listOf("com.newrelic.agent"), TrackerSignature.Kind.ANALYTICS),
            TrackerSignature("Sentry", listOf("io.sentry"), TrackerSignature.Kind.CRASH),
            TrackerSignature("Bugsnag", listOf("com.bugsnag"), TrackerSignature.Kind.CRASH),
            TrackerSignature("Instabug", listOf("com.instabug"), TrackerSignature.Kind.CRASH),
            TrackerSignature("OneSignal", listOf("com.onesignal"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("Braze", listOf("com.braze", "com.appboy"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("CleverTap", listOf("com.clevertap"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("MoEngage", listOf("com.moengage"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("Airship", listOf("com.urbanairship"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("Batch", listOf("com.batch.android"), TrackerSignature.Kind.MARKETING),
            TrackerSignature("Smartlook", listOf("com.smartlook"), TrackerSignature.Kind.SESSION_RECORDING),
            TrackerSignature("UXCam", listOf("com.uxcam"), TrackerSignature.Kind.SESSION_RECORDING),
            TrackerSignature("Unity Ads", listOf("com.unity3d.ads", "com.unity3d.services"), TrackerSignature.Kind.ADS),
            TrackerSignature("AppLovin", listOf("com.applovin"), TrackerSignature.Kind.ADS),
            TrackerSignature("ironSource", listOf("com.ironsource"), TrackerSignature.Kind.ADS),
            TrackerSignature("Vungle", listOf("com.vungle"), TrackerSignature.Kind.ADS),
            TrackerSignature("Chartboost", listOf("com.chartboost"), TrackerSignature.Kind.ADS),
            TrackerSignature("InMobi", listOf("com.inmobi"), TrackerSignature.Kind.ADS),
            TrackerSignature("Mintegral", listOf("com.mbridge"), TrackerSignature.Kind.ADS),
            TrackerSignature("Pangle (ByteDance)", listOf("com.bytedance.sdk.openadsdk"), TrackerSignature.Kind.ADS),
            TrackerSignature("Criteo", listOf("com.criteo"), TrackerSignature.Kind.ADS),
            TrackerSignature("Taboola", listOf("com.taboola"), TrackerSignature.Kind.ADS),
            TrackerSignature("Outbrain", listOf("com.outbrain"), TrackerSignature.Kind.ADS),
        )

    /** Matches class descriptors ("Lcom/appsflyer/AppsFlyerLib;") against signatures. */
    fun match(descriptors: Set<String>): List<TrackerSignature> {
        val prefixes = all.flatMap { s -> s.packages.map { "L" + it.replace('.', '/') + "/" to s } }
        return prefixes.filter { (p, _) -> descriptors.any { it.startsWith(p) } }.map { it.second }.distinct()
    }
}

/**
 * Reads class names from an app's code (DEX string table) without running it.
 * Keeps only package-level descriptors (first 4 path parts) to save memory.
 */
object DexReader {
    private const val MAX_PARTS = 4

    fun packagesOf(apk: File): Set<String> {
        val out = HashSet<String>()
        try {
            ZipFile(apk).use { zip ->
                zip
                    .entries()
                    .asSequence()
                    .filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                    .forEach { entry -> zip.getInputStream(entry).use { readStrings(it, out) } }
            }
        } catch (_: IOException) {
            // Unreadable APK: no result.
        }
        return out
    }

    internal fun readStrings(
        input: InputStream,
        out: MutableSet<String>,
    ) {
        val bytes = input.readBytes()
        if (bytes.size < HEADER ||
            bytes[0] != 'd'.code.toByte() ||
            bytes[1] != 'e'.code.toByte() ||
            bytes[2] != 'x'.code.toByte()
        ) {
            return
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = buf.getInt(STRING_IDS_SIZE)
        val idsOff = buf.getInt(STRING_IDS_OFF)
        if (count < 0 || idsOff < 0 || idsOff + count * 4L > bytes.size) return
        for (i in 0 until count) {
            var pos = buf.getInt(idsOff + i * 4)
            if (pos < 0 || pos >= bytes.size) continue
            // Skip ULEB128 length.
            while (pos < bytes.size && bytes[pos].toInt() and 0x80 != 0) pos++
            pos++
            if (pos >= bytes.size || bytes[pos] != 'L'.code.toByte()) continue
            val end = bytes.indexOfZero(pos)
            val s = String(bytes, pos, end - pos, Charsets.UTF_8)
            if (!s.contains('/')) continue
            val parts = s.split('/')
            out += parts.take(MAX_PARTS).joinToString("/") + "/"
        }
    }

    private fun ByteArray.indexOfZero(from: Int): Int {
        var i = from
        while (i < size && this[i] != 0.toByte()) i++
        return i
    }

    private const val HEADER = 0x70
    private const val STRING_IDS_SIZE = 0x38
    private const val STRING_IDS_OFF = 0x3C
}
