package eu.lelaps.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.UserAction

enum class EventKind { CALL, MESSAGE, LINK, WEB, APP, DEVICE, WIFI, SIM, BREACH }

/**
 * One protection event for the history screen and weekly score.
 * [subject] is a short, display-safe label (e.g. masked number or host), never full message text.
 */
@Entity(tableName = "events", indices = [Index("timeMillis"), Index("kind")])
data class ProtectionEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMillis: Long,
    val kind: EventKind,
    val level: RiskLevel,
    val reasons: List<ReasonCode>,
    val action: UserAction = UserAction.NONE,
    val subject: String,
    val packageName: String? = null,
)

/** Numbers the user reported (plan F6). Stays on the phone. */
@Entity(tableName = "reported_numbers")
data class ReportedNumber(
    /** E.164, e.g. +306912345678 */
    @PrimaryKey val number: String,
    val reportedAt: Long,
    val isScam: Boolean = true,
)

enum class CommunityStatus { PENDING, SENT, FAILED }

/**
 * A number the user chose to share with "Protect the community" (Phase 19a).
 * [reason] = eu.lelaps.core.community.Reason.code. Kept on the phone to show "Sent".
 */
@Entity(tableName = "community_reports")
data class CommunityReport(
    @PrimaryKey val number: String,
    val reason: Int,
    val company: String?,
    val createdAt: Long,
    val status: CommunityStatus,
)

/** Tracker or blocked-domain counts per app per day (plan F3). */
@Entity(tableName = "domain_stats", primaryKeys = ["day", "packageName", "domain"], indices = [Index("day")])
data class DomainStat(
    /** yyyymmdd */
    val day: Int,
    val packageName: String,
    val domain: String,
    val category: DomainCategory,
    val count: Int,
)

/** SPYWARE: a known server of paid spyware (Phase 32). Stored by name, so new values need no migration. */
enum class DomainCategory { TRACKER, SCAM, MALWARE, CUSTOM, APP_BLOCKED, SPYWARE }

/** "Suspicious messages" list (plan §5). Text stays on the phone only. */
@Entity(tableName = "suspicious_messages", indices = [Index("receivedAt")])
data class SuspiciousMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val receivedAt: Long,
    val sourcePackage: String,
    val sender: String,
    val text: String,
    val level: RiskLevel,
    val reasons: List<ReasonCode>,
)
