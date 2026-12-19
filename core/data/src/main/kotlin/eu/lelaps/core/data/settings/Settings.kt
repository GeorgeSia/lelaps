package eu.lelaps.core.data.settings

import kotlinx.serialization.Serializable

/** plan.md §5: what the app does in each case. */
@Serializable
enum class CallResponse { NOTIFY, SILENCE_AND_NOTIFY, BLOCK }

@Serializable
enum class LinkResponse { WARN, BLOCK }

@Serializable
enum class MessageResponse { MARK, MOVE_TO_LIST }

@Serializable
enum class AppResponse { ALERT, ALERT_AND_UNINSTALL_GUIDE }

@Serializable
data class ResponseSettings(
    val knownScamCall: CallResponse = CallResponse.SILENCE_AND_NOTIFY,
    val suspiciousCall: CallResponse = CallResponse.NOTIFY,
    /** Shared list: advertising, a company or other unwanted calls (Phase 19a). */
    val unwantedCall: CallResponse = CallResponse.NOTIFY,
    val dangerousLink: LinkResponse = LinkResponse.BLOCK,
    val riskyMessage: MessageResponse = MessageResponse.MARK,
    val riskyApp: AppResponse = AppResponse.ALERT_AND_UNINSTALL_GUIDE,
)

/** Upstream DNS server. Quad9 is the default (plan F1). */
@Serializable
data class DnsServer(
    val kind: Kind = Kind.DOH,
    /** DoH: full URL. DoT: host name. PLAIN: IP address. */
    val address: String = QUAD9_DOH,
) {
    @Serializable
    enum class Kind { DOH, DOT, PLAIN }

    companion object {
        const val QUAD9_DOH = "https://dns.quad9.net/dns-query"
        val QUAD9 = DnsServer()
    }
}

@Serializable
data class CustomList(
    val url: String,
    val enabled: Boolean = true,
)

/** An app the user marked "I trust this app". Bound to its signing key (SHA-256, hex). */
@Serializable
data class TrustedApp(
    val packageName: String,
    val signer: String,
)

/** Phase 29: whose repeated calls ring through silent / vibrate. */
@Serializable
enum class RepeatCallers { OFF, PICKED, FAVORITES, ALL }

/** A person picked from the contacts for Phase 29. Kept only on the phone. */
@Serializable
data class PickedPerson(
    val name: String,
    val number: String = "",
)

/** Phase 29 "Someone needs me": a 2nd call within [minutes] rings, even on silent or vibrate. */
@Serializable
data class RepeatCallSettings(
    val who: RepeatCallers = RepeatCallers.OFF,
    val minutes: Int = DEFAULT_MINUTES,
    val people: List<PickedPerson> = emptyList(),
    /** Names (as shown by the phone) turned off with "Not for this person". */
    val skip: List<String> = emptyList(),
) {
    /** Minutes, kept between [MIN_MINUTES] and [MAX_MINUTES]. */
    fun window(): Int = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    companion object {
        const val DEFAULT_MINUTES = 5
        const val MIN_MINUTES = 2
        const val MAX_MINUTES = 15
    }
}

/** All user settings. Stored as one JSON value. New fields need defaults. */
@Serializable
data class AppSettings(
    val onboardingDone: Boolean = false,
    /** ISO country code chosen by the user. Null = detect from SIM. */
    val countryOverride: String? = null,
    /** Language tag chosen in the app ("el", "en"). Null = phone language. */
    val language: String? = null,
    val responses: ResponseSettings = ResponseSettings(),
    val webProtection: Boolean = true,
    val blockTrackers: Boolean = true,
    val dnsServer: DnsServer = DnsServer.QUAD9,
    val customLists: List<CustomList> = emptyList(),
    val ownBlockedDomains: Set<String> = emptySet(),
    val ownAllowedDomains: Set<String> = emptySet(),
    /** Packages with no internet at all (plan F2). */
    val appsWithoutInternet: Set<String> = emptySet(),
    /** Packages where trackers are allowed (user exception). */
    val appsTrackersAllowed: Set<String> = emptySet(),
    /** Expanding short links sends the link to the short-link service (§2). Off until user agrees. */
    val expandShortLinks: Boolean = false,
    val aiTextCheck: Boolean = true,
    /** Phase 22.9, debug builds only: check messages without alerts and keep only counts. */
    val trialMode: Boolean = false,
    val wifiWarning: Boolean = true,
    val simSwapAlert: Boolean = true,
    val bankCallWarning: Boolean = true,
    val weeklyScore: Boolean = true,
    /** Epoch millis until when web protection is paused (Quick Settings "pause 5 min"). */
    val pausedUntil: Long = 0,
    /** Phase 25: set with "Pause on this network"; the pause ends when the phone uses another network. */
    val pausedNetwork: String? = null,
    /** Phase 25.3: Google's rating window was asked once; never again. */
    val reviewAsked: Boolean = false,
    /** Apps the user trusts. Known malware still alerts. */
    val trustedApps: List<TrustedApp> = emptyList(),
    val repeatCalls: RepeatCallSettings = RepeatCallSettings(),
)
