package eu.lelaps.core.community

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Why a number was reported ("Protect the community", Phase 19a).
 * Declaration order is the tie-break order: on equal votes the earlier reason wins (scam first).
 */
@Serializable
enum class Reason(
    val code: Int,
) {
    @SerialName("scam")
    SCAM(0),

    @SerialName("company")
    COMPANY(1),

    @SerialName("sales")
    SALES(2),

    @SerialName("other")
    OTHER(3),
    ;

    companion object {
        fun ofCode(code: Int): Reason? = entries.firstOrNull { it.code == code }
    }
}

/** What the phone sends for one report. [appId] is a random ID made on the phone (not linked to the person). */
@Serializable
data class ReportRequest(
    val number: String,
    val reason: Reason,
    val company: String? = null,
    val country: String,
    val appId: String,
) {
    /**
     * SHA-256 (hex) of every field. The phone puts it in the Play Integrity request,
     * the server recomputes it, so a token works only for this exact report.
     */
    fun requestHash(): String {
        val text = listOf("v1", number, reason.code.toString(), company.orEmpty(), country, appId).joinToString("|")
        return MessageDigest
            .getInstance("SHA-256")
            .digest(text.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}

/** Input checks shared by app (before sending) and server (on receipt). */
object ReportCheck {
    const val MAX_NAME = 40
    private val e164 = Regex("^\\+[1-9][0-9]{6,14}$")
    private val name = Regex("^[\\p{L}\\p{N} .&'\\-]{1,$MAX_NAME}$")
    private val country = Regex("^[A-Z]{2}$")
    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    fun isNumber(number: String): Boolean = e164.matches(number)

    fun isName(raw: String): Boolean = name.matches(tidyName(raw))

    fun tidyName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    /** Returns the report with a tidied company name, or why it is refused (no user data in the message). */
    fun check(r: ReportRequest): Outcome<ReportRequest> {
        val company = r.company?.let(::tidyName)?.ifEmpty { null }
        val problem =
            when {
                !isNumber(r.number) -> "bad number"
                !country.matches(r.country) -> "bad country"
                !uuid.matches(r.appId) -> "bad app id"
                company != null && r.reason != Reason.COMPANY -> "name without company reason"
                company != null && !name.matches(company) -> "bad company name"
                else -> null
            }
        return if (problem == null) {
            Outcome.Success(r.copy(company = company))
        } else {
            Outcome.Failure(AppError.Invalid(problem))
        }
    }
}

/** Numbers that can never be listed: short numbers (emergency, services) and numbers the operator protects. */
object ProtectedNumbers {
    private const val MIN_DIGITS = 7

    fun isProtected(
        e164: String,
        extra: Set<String>,
    ): Boolean = e164.removePrefix("+").length < MIN_DIGITS || e164 in extra
}
