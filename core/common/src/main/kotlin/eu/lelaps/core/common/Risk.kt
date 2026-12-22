package eu.lelaps.core.common

/** The 3 alert levels shown to users: 🟢 safe, 🟡 careful, 🔴 danger. */
enum class RiskLevel {
    SAFE,
    CAUTION,
    DANGER,
    ;

    fun max(other: RiskLevel): RiskLevel = if (other.ordinal > ordinal) other else this
}

/** One clear action per alert. UI maps each to a string resource. */
enum class UserAction {
    NONE,
    DO_NOT_TAP_LINK,
    HANG_UP,
    DO_NOT_CALL_BACK,
    DO_NOT_REPLY,
    DELETE_MESSAGE,

    /** The message asks for money in a way no real company uses (Phase 23). */
    DO_NOT_PAY,

    /** Call the company the message claims to be from, at its official number (Phase 23). */
    CALL_COMPANY,
    UNINSTALL_APP,
    REVIEW_APP,
    CHANGE_PASSWORD,
    CALL_YOUR_BANK,
    USE_TRUSTED_WIFI,
    OPEN_SETTINGS,

    /** Open the steps for known spyware or stalkerware (Phase 32). */
    GET_HELP,
}

/** Why a check gave its level. UI maps each to a string resource. Never holds user data. */
enum class ReasonCode {
    // Links
    LINK_ON_BLOCKLIST,
    LINK_NEW_DOMAIN,
    LINK_LOOKALIKE_BRAND,
    LINK_MIXED_SCRIPT,
    LINK_PUNYCODE,
    LINK_IP_ADDRESS,
    LINK_SHORTENED,
    LINK_SHORTENED_TO_RISKY,
    LINK_RISKY_TLD,
    LINK_HTTP_LOGIN,
    LINK_HIDDEN_ADDRESS,

    /** The link downloads an Android app file (.apk): a strong sign in a message (Phase 22). */
    LINK_APP_FILE,

    /** More links than Lelaps checks in one message (security check M4): a strong sign. */
    LINK_TOO_MANY,

    // Messages
    TEXT_PATTERN_COURIER,
    TEXT_PATTERN_BANK,
    TEXT_PATTERN_GOV_TAX,
    TEXT_PATTERN_UTILITY,
    TEXT_PATTERN_FAMILY_NEW_NUMBER,
    TEXT_PATTERN_PRIZE,
    TEXT_PATTERN_INVESTMENT,
    TEXT_URGENCY,

    /** Asks to pay with gift cards, Paysafecard or crypto (Phase 23). */
    TEXT_PATTERN_PAYMENT_METHOD,

    /** Asks for payment to a bank account in another country (Phase 23). */
    TEXT_IBAN_FOREIGN,

    /** Names a local company but asks for payment to a bank account in another country (Phase 23). */
    TEXT_IBAN_FOREIGN_FOR_COMPANY,
    TEXT_AI_SCAM,

    /** Lelaps' own text model says the wording looks like scam messages (Phase 22). */
    TEXT_MODEL,

    /** Hides letters inside words or uses look-alike letters from another alphabet to get past checks. */
    TEXT_HIDDEN_LETTERS,

    /** Sender name copies a known company with a small change ("E1TA", "Eur0bank"). */
    SENDER_LOOKALIKE,

    /** A company is named, but the message comes from a personal phone number. */
    SENDER_PERSONAL_NUMBER,

    // Calls
    CALL_PREMIUM_RATE,
    CALL_WANGIRI_COUNTRY,
    CALL_USER_REPORTED,
    CALL_SHARED_LIST,

    /** On the shared list for sales, a company or other unwanted calls (Phase 19a). */
    CALL_SHARED_UNWANTED,
    CALL_HIDDEN_NUMBER,

    // Device / apps
    APP_ACCESSIBILITY,
    APP_OVERLAY,
    APP_DEVICE_ADMIN,
    APP_NOTIFICATION_ACCESS,
    APP_NOT_FROM_PLAY,
    APP_KNOWN_MALWARE,

    /** An app tried to reach a known server of paid spyware (Phase 32). */
    SPYWARE_SERVER,

    /** The app is known paid spyware: same signing key, or same name and not from Play (Phase 32). */
    APP_KNOWN_SPYWARE,

    /** A Play app with the same name as a known spyware app; Play names are unique, so it may be the real app. */
    APP_SPYWARE_NAME,

    /** The app is on the stalkerware list: it can share location, messages or calls with another person. */
    APP_STALKERWARE,
    BANK_APP_DURING_CALL,
    SIM_CHANGED,
    SIGNAL_LOST,
    WIFI_OPEN,
}

data class Verdict(
    val level: RiskLevel,
    val reasons: List<ReasonCode> = emptyList(),
    val action: UserAction = UserAction.NONE,
) {
    companion object {
        val SAFE = Verdict(RiskLevel.SAFE)
    }
}

/** Joins verdicts: highest level wins, reasons merge, action of the highest verdict stays. */
fun Iterable<Verdict>.combine(): Verdict {
    val list = toList()
    if (list.isEmpty()) return Verdict.SAFE
    val top = list.maxBy { it.level.ordinal }
    return Verdict(
        level = top.level,
        reasons = list.flatMap { it.reasons }.distinct(),
        action = top.action,
    )
}
