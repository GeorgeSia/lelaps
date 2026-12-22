package eu.lelaps.core.ui.text

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.UserAction
import eu.lelaps.core.ui.R

/** Short, plain reason text for users. No technical words. */
@StringRes
fun ReasonCode.textRes(): Int =
    when (this) {
        ReasonCode.LINK_ON_BLOCKLIST -> R.string.reason_link_blocklist
        ReasonCode.LINK_NEW_DOMAIN -> R.string.reason_link_new
        ReasonCode.LINK_LOOKALIKE_BRAND -> R.string.reason_link_lookalike
        ReasonCode.LINK_MIXED_SCRIPT -> R.string.reason_link_mixed_script
        ReasonCode.LINK_PUNYCODE -> R.string.reason_link_mixed_script
        ReasonCode.LINK_IP_ADDRESS -> R.string.reason_link_ip
        ReasonCode.LINK_SHORTENED -> R.string.reason_link_short
        ReasonCode.LINK_SHORTENED_TO_RISKY -> R.string.reason_link_short_risky
        ReasonCode.LINK_RISKY_TLD -> R.string.reason_link_risky_ending
        ReasonCode.LINK_HTTP_LOGIN -> R.string.reason_link_not_secure
        ReasonCode.LINK_HIDDEN_ADDRESS -> R.string.reason_link_hidden
        ReasonCode.LINK_APP_FILE -> R.string.reason_link_app_file
        ReasonCode.LINK_TOO_MANY -> R.string.reason_link_too_many
        ReasonCode.TEXT_PATTERN_COURIER -> R.string.reason_text_courier
        ReasonCode.TEXT_PATTERN_BANK -> R.string.reason_text_bank
        ReasonCode.TEXT_PATTERN_GOV_TAX -> R.string.reason_text_gov
        ReasonCode.TEXT_PATTERN_UTILITY -> R.string.reason_text_utility
        ReasonCode.TEXT_PATTERN_FAMILY_NEW_NUMBER -> R.string.reason_text_family
        ReasonCode.TEXT_PATTERN_PRIZE -> R.string.reason_text_prize
        ReasonCode.TEXT_PATTERN_INVESTMENT -> R.string.reason_text_investment
        ReasonCode.TEXT_URGENCY -> R.string.reason_text_urgency
        ReasonCode.TEXT_PATTERN_PAYMENT_METHOD -> R.string.reason_text_payment_method
        ReasonCode.TEXT_IBAN_FOREIGN -> R.string.reason_text_iban_foreign
        ReasonCode.TEXT_IBAN_FOREIGN_FOR_COMPANY -> R.string.reason_text_iban_foreign_company
        ReasonCode.TEXT_AI_SCAM -> R.string.reason_text_ai
        ReasonCode.TEXT_MODEL -> R.string.reason_text_ai
        ReasonCode.TEXT_HIDDEN_LETTERS -> R.string.reason_text_hidden_letters
        ReasonCode.SENDER_LOOKALIKE -> R.string.reason_sender_lookalike
        ReasonCode.SENDER_PERSONAL_NUMBER -> R.string.reason_sender_personal_number
        ReasonCode.CALL_PREMIUM_RATE -> R.string.reason_call_premium
        ReasonCode.CALL_WANGIRI_COUNTRY -> R.string.reason_call_wangiri
        ReasonCode.CALL_USER_REPORTED -> R.string.reason_call_reported
        ReasonCode.CALL_SHARED_LIST -> R.string.reason_call_shared
        ReasonCode.CALL_SHARED_UNWANTED -> R.string.reason_call_shared_unwanted
        ReasonCode.CALL_HIDDEN_NUMBER -> R.string.reason_call_hidden
        ReasonCode.APP_ACCESSIBILITY -> R.string.reason_app_accessibility
        ReasonCode.APP_OVERLAY -> R.string.reason_app_overlay
        ReasonCode.APP_DEVICE_ADMIN -> R.string.reason_app_admin
        ReasonCode.APP_NOTIFICATION_ACCESS -> R.string.reason_app_notifications
        ReasonCode.APP_NOT_FROM_PLAY -> R.string.reason_app_not_play
        ReasonCode.APP_KNOWN_MALWARE -> R.string.reason_app_malware
        ReasonCode.SPYWARE_SERVER -> R.string.reason_spyware_server
        ReasonCode.APP_KNOWN_SPYWARE -> R.string.reason_app_spyware
        ReasonCode.APP_SPYWARE_NAME -> R.string.reason_app_spyware_name
        ReasonCode.APP_STALKERWARE -> R.string.reason_app_stalkerware
        ReasonCode.BANK_APP_DURING_CALL -> R.string.reason_bank_during_call
        ReasonCode.SIM_CHANGED -> R.string.reason_sim_changed
        ReasonCode.SIGNAL_LOST -> R.string.reason_signal_lost
        ReasonCode.WIFI_OPEN -> R.string.reason_wifi_open
    }

@StringRes
fun UserAction.textRes(): Int? =
    when (this) {
        UserAction.NONE -> null
        UserAction.DO_NOT_TAP_LINK -> R.string.action_do_not_tap
        UserAction.HANG_UP -> R.string.action_hang_up
        UserAction.DO_NOT_CALL_BACK -> R.string.action_do_not_call_back
        UserAction.DO_NOT_REPLY -> R.string.action_do_not_reply
        UserAction.DELETE_MESSAGE -> R.string.action_delete_message
        UserAction.DO_NOT_PAY -> R.string.action_do_not_pay
        UserAction.CALL_COMPANY -> R.string.action_call_company_generic
        UserAction.UNINSTALL_APP -> R.string.action_uninstall
        UserAction.REVIEW_APP -> R.string.action_review_app
        UserAction.CHANGE_PASSWORD -> R.string.action_change_password
        UserAction.CALL_YOUR_BANK -> R.string.action_call_bank
        UserAction.USE_TRUSTED_WIFI -> R.string.action_trusted_wifi
        UserAction.OPEN_SETTINGS -> R.string.action_open_settings
        UserAction.GET_HELP -> R.string.action_get_help
    }

/**
 * The action text; for [UserAction.CALL_COMPANY] with the company's name and official number when known
 * (Phase 23.4). Saved alerts without a company get the general text.
 */
fun UserAction.text(
    context: Context,
    companyName: String? = null,
    companyPhone: String? = null,
): String? =
    if (this == UserAction.CALL_COMPANY && companyName != null && companyPhone != null) {
        context.getString(R.string.action_call_company, companyName, companyPhone)
    } else {
        textRes()?.let(context::getString)
    }

/** Opens the phone app with [phone] filled in; the user presses call. Needs no call permission. */
fun dialIntent(phone: String): Intent =
    Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))

/** Opens the phone app with [phone] filled in. False on phones without a phone app (some tablets). */
fun openDialer(
    context: Context,
    phone: String,
): Boolean =
    try {
        context.startActivity(dialIntent(phone).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Dialer", "no phone app", e)
        false
    }
