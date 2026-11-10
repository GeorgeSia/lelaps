package eu.lelaps.core.data.country

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/** Countries with a region pack. Order = rollout order. */
object SupportedCountries {
    val all = listOf("GR")
    const val DEFAULT = "GR"

    fun isSupported(code: String?) = code != null && code.uppercase() in all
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

    /** Like [detect], but falls back to a supported pack country. */
    fun packCountry(override: String?): String {
        val detected = detect(override)
        return if (SupportedCountries.isSupported(detected)) detected!! else SupportedCountries.DEFAULT
    }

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
