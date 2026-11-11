package eu.lelaps.core.rules

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A company that tracks people in apps (v1.2, privacy report details).
 * Our own list: facts written from each company's own documents ([source]). No third-party tracker database.
 */
@Serializable
data class TrackerCompany(
    /** Stable id, e.g. "appsflyer". */
    val id: String,
    /** Name shown to the user, e.g. "AppsFlyer". */
    val name: String,
    val kind: TrackerKind,
    /** Web addresses the company uses (a match also covers sub-addresses), e.g. "appsflyer.com". */
    val domains: List<String>,
    /** Code packages of its SDK inside apps, e.g. "com.appsflyer". */
    val sdkPackages: List<String> = emptyList(),
    /** What the company says it collects through its SDK. */
    val collects: List<CollectedData>,
    /** The company's own privacy or developer page (https). */
    val source: String,
)

@Serializable
enum class TrackerKind {
    @SerialName("analytics")
    ANALYTICS,

    @SerialName("ads")
    ADS,

    /** Measures which ad made you install or buy. */
    @SerialName("attribution")
    ATTRIBUTION,

    @SerialName("crash")
    CRASH,

    @SerialName("session_recording")
    SESSION_RECORDING,

    @SerialName("marketing")
    MARKETING,
}

/** Kinds of data a tracker collects. Kept coarse on purpose: easy to explain, easy to check. */
@Serializable
enum class CollectedData {
    @SerialName("ad_id")
    AD_ID,

    @SerialName("device_id")
    DEVICE_ID,

    /** Phone model, system version, language, screen. */
    @SerialName("device_info")
    DEVICE_INFO,

    /** Screens opened, buttons tapped, time in the app. */
    @SerialName("app_usage")
    APP_USAGE,

    /** City or area, usually from the internet address. */
    @SerialName("approx_location")
    APPROX_LOCATION,

    /** GPS location, only when the app has it and passes it on. */
    @SerialName("precise_location")
    PRECISE_LOCATION,

    @SerialName("purchases")
    PURCHASES,

    /** Email or phone number, when the app passes it on (often hashed). */
    @SerialName("contact_info")
    CONTACT_INFO,

    @SerialName("crash_logs")
    CRASH_LOGS,

    /** Recordings or screenshots of what you do on screen. */
    @SerialName("screen_content")
    SCREEN_CONTENT,
}

/** Finds tracker companies by web address or by SDK code. Pure: no Android. */
class TrackerCatalog(
    val companies: List<TrackerCompany>,
) {
    private val byDomain: Map<String, TrackerCompany> =
        buildMap { companies.forEach { c -> c.domains.forEach { d -> putIfAbsent(d.lowercase(), c) } } }

    private val sdkPrefixes: List<Pair<String, TrackerCompany>> =
        companies.flatMap { c -> c.sdkPackages.map { "L" + it.replace('.', '/') + "/" to c } }

    /** Company that owns [domain] or one of its parent addresses; the longest match wins. */
    fun companyFor(domain: String): TrackerCompany? {
        var d = domain.trim().trimEnd('.').lowercase()
        while (d.isNotEmpty()) {
            byDomain[d]?.let { return it }
            val dot = d.indexOf('.')
            if (dot < 0) return null
            d = d.substring(dot + 1)
        }
        return null
    }

    /** Companies whose SDK code is in [descriptors] (class names like "Lcom/appsflyer/AppsFlyerLib;"). */
    fun sdksIn(descriptors: Set<String>): List<TrackerCompany> =
        sdkPrefixes
            .filter { (p, _) -> descriptors.any { it.startsWith(p) } }
            .map { it.second }
            .distinctBy { it.id }
}
