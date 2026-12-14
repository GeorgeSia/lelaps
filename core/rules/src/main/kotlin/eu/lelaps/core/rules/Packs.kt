package eu.lelaps.core.rules

import eu.lelaps.core.common.Log
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonArray

/**
 * Country rule pack (plan.md §7). Small, static, signed. No user data.
 * User-visible texts are maps: language code -> text ("el", "en").
 */
@Serializable
data class RegionPack(
    val schema: Int = SCHEMA,
    /** Must be "region". Signed with the payload, so a pack cannot be served under another name. */
    val type: String,
    /** ISO 3166-1 alpha-2, upper case, e.g. "GR". */
    val country: String,
    /** Grows with each release, e.g. 2026111001. Older versions are rejected. */
    val version: Long,
    val issuedAt: String,
    val callingCode: String,
    val languages: List<String>,
    /** E.164 prefixes of premium-rate numbers, e.g. "+30901". */
    val premiumPrefixes: List<String> = emptyList(),
    @Serializable(with = PatternList::class)
    val scamPatterns: List<ScamPattern> = emptyList(),
    /** Local brands often copied by scammers (banks, couriers, tax office). */
    val brands: List<Brand> = emptyList(),
    /** Package names of local banking apps (plan F13). */
    val bankApps: List<String> = emptyList(),
    val contacts: Contacts,
    val noCallRegister: NoCallRegister? = null,
    val news: List<NewsItem> = emptyList(),
    /** Companies that often call (telecom, energy, banks): quick picks for "Protect the community" (Phase 19a). */
    val companies: List<String> = emptyList(),
) {
    companion object {
        const val SCHEMA = 1
    }
}

/** Rules that are the same for all countries. */
@Serializable
data class GlobalPack(
    val schema: Int = RegionPack.SCHEMA,
    /** Must be "global". */
    val type: String,
    val version: Long,
    val issuedAt: String,
    /** Country calling codes often used for Wangiri missed calls, e.g. "+216". */
    val wangiriCallingCodes: List<String> = emptyList(),
    /**
     * Premium-rate number starts of every country with a pack, e.g. "+39892". A call from one of them is
     * dangerous in any country (calling back costs a lot), not only in the country the number belongs to.
     */
    val premiumPrefixes: List<String> = emptyList(),
    /** Apps whose notifications we read for message checks (plan F7). */
    val messagingApps: List<String> = emptyList(),
    val shortenerDomains: List<String> = emptyList(),
    val riskyTlds: List<String> = emptyList(),
    val brands: List<Brand> = emptyList(),
    @Serializable(with = PatternList::class)
    val scamPatterns: List<ScamPattern> = emptyList(),
    /** App stores of phone makers (package names). Trusted like Google Play when preinstalled. */
    val makerStores: List<String> = emptyList(),
    /** Package name starts of phone-maker apps (e.g. "com.samsung."). Used only for apps on the shared system key. */
    val makerPrefixes: List<String> = emptyList(),
    /** Tracker companies: who they are and what they collect (v1.2 privacy report, SDK scan). */
    val trackerCompanies: List<TrackerCompany> = emptyList(),
)

@Serializable
data class ScamPattern(
    val id: String,
    val category: PatternCategory,
    /** Language code, or "*" for any. */
    val language: String = "*",
    /** Each entry is a regex. All must match (AND). Case-insensitive. */
    val all: List<String> = emptyList(),
    /** Each entry is a regex. At least one must match (OR). Empty = no condition. */
    val any: List<String> = emptyList(),
    /** 1 = weak sign, 2 = strong sign, 3 = almost sure. */
    val weight: Int = 1,
)

@Serializable
enum class PatternCategory {
    @SerialName("courier")
    COURIER,

    @SerialName("bank")
    BANK,

    @SerialName("gov_tax")
    GOV_TAX,

    @SerialName("utility")
    UTILITY,

    @SerialName("family_new_number")
    FAMILY_NEW_NUMBER,

    @SerialName("prize")
    PRIZE,

    @SerialName("investment")
    INVESTMENT,

    @SerialName("urgency")
    URGENCY,

    /** Asks to pay with gift cards, Paysafecard, crypto or money transfer shops: untraceable (Phase 23). */
    @SerialName("payment_method")
    PAYMENT_METHOD,
}

/**
 * Pattern list that skips a pattern it cannot read (a category added after this app version) instead of
 * refusing the whole pack (Phase 23.1). Old apps then keep getting list and pack updates.
 */
internal object PatternList : KSerializer<List<ScamPattern>> {
    private val delegate = ListSerializer(ScamPattern.serializer())
    override val descriptor = delegate.descriptor

    override fun serialize(
        encoder: Encoder,
        value: List<ScamPattern>,
    ) = delegate.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<ScamPattern> {
        val json = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        return json.decodeJsonElement().jsonArray.mapNotNull { element ->
            try {
                json.json.decodeFromJsonElement(ScamPattern.serializer(), element)
            } catch (e: SerializationException) {
                Log.i("Packs", "pattern skipped: ${e.message?.take(MAX_MESSAGE)}")
                null
            }
        }
    }

    private const val MAX_MESSAGE = 120
}

@Serializable
data class Brand(
    val name: String,
    /** Real domains of the brand. Lookalikes of these are flagged. */
    val domains: List<String>,
    /** Words that show the brand in a message, lower case. */
    val keywords: List<String> = emptyList(),
    /** Official customer phone from the company's own site, as people dial it ("11770", "210 3500000"). Phase 23. */
    val phone: String? = null,
    /** Countries of the bank accounts the company is paid into (IBAN prefix, e.g. "GR"). Empty = unknown. */
    val ibanCountries: List<String> = emptyList(),
    /**
     * Phase 26: only copies of its sites count (news sites). People share these links all the time, so the name in a
     * message or a sender name is not a sign.
     */
    val linksOnly: Boolean = false,
)

@Serializable
data class Contact(
    val name: Map<String, String>,
    val phone: String? = null,
    val url: String? = null,
    val email: String? = null,
)

@Serializable
data class Contacts(
    val police: Contact,
    val cyberCrime: Contact? = null,
    val consumer: Contact? = null,
    val dataProtection: Contact? = null,
)

@Serializable
data class NoCallRegister(
    val name: Map<String, String>,
    val steps: Map<String, List<String>>,
    val url: String? = null,
)

@Serializable
data class NewsItem(
    val id: String,
    val date: String,
    val title: Map<String, String>,
    val body: Map<String, String>,
    val url: String? = null,
)

/** Text in [language], else English, else any. */
fun Map<String, String>.localized(language: String): String =
    this[language] ?: this["en"] ?: values.firstOrNull().orEmpty()
