package eu.lelaps.core.data.country

import android.content.Context
import android.telephony.TelephonyManager
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

/** Countries the user can pick (EU and UK). A country gets its local rules once its pack is published. */
object SupportedCountries {
    val all =
        listOf(
            "AT",
            "BE",
            "BG",
            "CY",
            "CZ",
            "DE",
            "DK",
            "EE",
            "ES",
            "FI",
            "FR",
            "GB",
            "GR",
            "HR",
            "HU",
            "IE",
            "IT",
            "LT",
            "LU",
            "LV",
            "MT",
            "NL",
            "PL",
            "PT",
            "RO",
            "SE",
            "SI",
            "SK",
        )

    /** Used only when the phone gives no country at all (no SIM, no network, no region in its language). */
    const val DEFAULT = "GR"
}

/** Country calling code of a country, e.g. "DE" -> "+49". Null if unknown. */
object CallingCodes {
    private val util: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    fun of(country: String): String? =
        util.getCountryCodeForRegion(country.uppercase()).takeIf {
            it > 0
        }?.let { "+$it" }
}

/** plan.md §7: country from SIM, user can override. */
class CountryDetector(
    private val simCountry: () -> String?,
    private val networkCountry: () -> String?,
    private val localeCountry: () -> String? = { Locale.getDefault().country },
) {
    /** Returns the override if set, else SIM, network, phone locale. Always upper case. Null if unknown. */
    fun detect(override: String?): String? =
        sequenceOf(override, simCountry(), networkCountry(), localeCountry())
            .mapNotNull { it?.trim()?.uppercase()?.takeIf { c -> c.length == 2 } }
            .firstOrNull()

    /**
     * The phone's country. Countries without a published pack keep their own code: numbers, bank accounts and
     * shared lists then follow the real country, and only the worldwide rules apply.
     */
    fun country(override: String?): String = detect(override) ?: SupportedCountries.DEFAULT

    companion object {
        fun from(context: Context): CountryDetector {
            val tm = context.getSystemService(TelephonyManager::class.java)
            return CountryDetector(
                simCountry = { tm?.simCountryIso },
                networkCountry = { tm?.networkCountryIso },
            )
        }
    }
}
