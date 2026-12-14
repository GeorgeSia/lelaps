package eu.lelaps.feature.calls

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.community.ListEntry
import eu.lelaps.core.community.Reason
import eu.lelaps.core.rules.GlobalPack
import eu.lelaps.core.rules.RegionPack

/** Normalized number + where it comes from. */
data class CallerNumber(
    val e164: String,
    /** e.g. "+30" */
    val callingCode: String,
    /** ISO country of the number, e.g. "TN". */
    val region: String?,
    /** A valid home or mobile number. Never premium rate, even when it starts like one (Reading 0118 vs UK 118). */
    val ordinary: Boolean = false,
)

/** plan F6: built-in number rules per country. Pure logic. */
object NumberRules {
    private val util: PhoneNumberUtil = PhoneNumberUtil.getInstance()
    private val ordinaryTypes =
        setOf(
            PhoneNumberUtil.PhoneNumberType.FIXED_LINE,
            PhoneNumberUtil.PhoneNumberType.MOBILE,
            PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE,
        )

    /** Parses a raw number as seen on this phone (local numbers use [phoneCountry]). */
    fun normalize(
        raw: String?,
        phoneCountry: String,
    ): CallerNumber? {
        if (raw.isNullOrBlank()) return null
        return try {
            val n = util.parse(raw, phoneCountry.uppercase())
            if (!util.isPossibleNumber(n)) return null
            CallerNumber(
                e164 = util.format(n, PhoneNumberUtil.PhoneNumberFormat.E164),
                callingCode = "+${n.countryCode}",
                region = util.getRegionCodeForNumber(n),
                ordinary = util.isValidNumber(n) && util.getNumberType(n) in ordinaryTypes,
            )
        } catch (_: NumberParseException) {
            null
        }
    }

    fun display(e164: String): String =
        try {
            util.format(util.parse(e164, null), PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL)
        } catch (_: NumberParseException) {
            e164
        }

    /**
     * DANGER = "known scam call" (user reported, scam on the shared list, premium rate).
     * CAUTION = "suspicious call" (Wangiri country) or "unwanted call" (shared list: sales, company, other).
     * Calls from your own country code are never marked Wangiri.
     */
    fun check(
        number: CallerNumber,
        region: RegionPack?,
        global: GlobalPack?,
        reported: Boolean,
        shared: ListEntry? = null,
        ownCallingCode: String? = region?.callingCode,
    ): Verdict {
        if (reported) return Verdict(RiskLevel.DANGER, listOf(ReasonCode.CALL_USER_REPORTED), UserAction.HANG_UP)
        if (shared?.reason == Reason.SCAM) {
            return Verdict(RiskLevel.DANGER, listOf(ReasonCode.CALL_SHARED_LIST), UserAction.HANG_UP)
        }
        // Prefixes of every country (global pack), not only the phone's own: a premium number abroad costs as much.
        val prefixes = region?.premiumPrefixes.orEmpty() + global?.premiumPrefixes.orEmpty()
        val premium = !number.ordinary && prefixes.any { number.e164.startsWith(it) }
        if (premium) return Verdict(RiskLevel.DANGER, listOf(ReasonCode.CALL_PREMIUM_RATE), UserAction.DO_NOT_CALL_BACK)
        if (shared != null) {
            return Verdict(RiskLevel.CAUTION, listOf(ReasonCode.CALL_SHARED_UNWANTED), UserAction.DO_NOT_CALL_BACK)
        }
        val own = ownCallingCode
        val wangiri =
            number.callingCode != own &&
                global?.wangiriCallingCodes.orEmpty().any { code -> number.e164.startsWith(code) }
        if (wangiri) {
            return Verdict(
                RiskLevel.CAUTION,
                listOf(ReasonCode.CALL_WANGIRI_COUNTRY),
                UserAction.DO_NOT_CALL_BACK,
            )
        }
        return Verdict.SAFE
    }
}
