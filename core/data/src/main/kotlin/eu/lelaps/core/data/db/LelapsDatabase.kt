package eu.lelaps.core.data.db

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import eu.lelaps.core.common.ReasonCode
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Insert
    suspend fun insert(event: ProtectionEvent): Long

    @Query("SELECT * FROM events ORDER BY timeMillis DESC LIMIT :limit")
    fun recent(limit: Int = 100): Flow<List<ProtectionEvent>>

    @Query("SELECT * FROM events WHERE timeMillis >= :since ORDER BY timeMillis DESC")
    suspend fun since(since: Long): List<ProtectionEvent>

    @Query("DELETE FROM events WHERE timeMillis < :before")
    suspend fun deleteOlderThan(before: Long): Int
}

@Dao
interface ReportedNumberDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(number: ReportedNumber)

    @Query("SELECT * FROM reported_numbers WHERE number = :number")
    suspend fun find(number: String): ReportedNumber?

    @Query("SELECT * FROM reported_numbers ORDER BY reportedAt DESC")
    fun all(): Flow<List<ReportedNumber>>

    @Query("DELETE FROM reported_numbers WHERE number = :number")
    suspend fun delete(number: String)
}

@Dao
interface CommunityReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(report: CommunityReport)

    @Query("SELECT * FROM community_reports WHERE number = :number")
    suspend fun find(number: String): CommunityReport?

    @Query("SELECT * FROM community_reports ORDER BY createdAt DESC")
    fun all(): Flow<List<CommunityReport>>

    @Query("SELECT * FROM community_reports WHERE status = 'PENDING' ORDER BY createdAt")
    suspend fun pending(): List<CommunityReport>

    @Query("UPDATE community_reports SET status = :status WHERE number = :number")
    suspend fun setStatus(
        number: String,
        status: CommunityStatus,
    )
}

@Dao
interface DomainStatDao {
    @Upsert
    suspend fun upsert(stat: DomainStat)

    @Query("SELECT * FROM domain_stats WHERE day = :day AND packageName = :pkg AND domain = :domain")
    suspend fun find(
        day: Int,
        pkg: String,
        domain: String,
    ): DomainStat?

    @Query(
        "UPDATE domain_stats SET count = count + :add WHERE day = :day AND packageName = :pkg AND domain = :domain",
    )
    suspend fun increment(
        day: Int,
        pkg: String,
        domain: String,
        add: Int,
    ): Int

    @Query("SELECT * FROM domain_stats WHERE day >= :fromDay ORDER BY count DESC")
    fun since(fromDay: Int): Flow<List<DomainStat>>

    @Query("DELETE FROM domain_stats WHERE day < :beforeDay")
    suspend fun deleteOlderThan(beforeDay: Int): Int
}

@Dao
interface SuspiciousMessageDao {
    @Insert
    suspend fun insert(message: SuspiciousMessage): Long

    @Query("SELECT * FROM suspicious_messages ORDER BY receivedAt DESC")
    fun all(): Flow<List<SuspiciousMessage>>

    @Query("DELETE FROM suspicious_messages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM suspicious_messages WHERE receivedAt < :before")
    suspend fun deleteOlderThan(before: Long): Int
}

class Converters {
    @TypeConverter
    fun reasonsToString(value: List<ReasonCode>): String = value.joinToString(",") { it.name }

    @TypeConverter
    fun stringToReasons(value: String): List<ReasonCode> =
        value.split(',').filter { it.isNotBlank() }.mapNotNull { name ->
            ReasonCode.entries.firstOrNull { it.name == name }
        }
}

@Database(
    entities = [
        ProtectionEvent::class, ReportedNumber::class, DomainStat::class, SuspiciousMessage::class,
        CommunityReport::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class LelapsDatabase : RoomDatabase() {
    abstract fun events(): EventDao

    abstract fun reportedNumbers(): ReportedNumberDao

    abstract fun domainStats(): DomainStatDao

    abstract fun suspiciousMessages(): SuspiciousMessageDao

    abstract fun communityReports(): CommunityReportDao

    companion object {
        const val NAME = "lelaps.db"
    }
}

/** Adds [add] to today's count, creating the row if needed. */
suspend fun DomainStatDao.count(
    day: Int,
    pkg: String,
    domain: String,
    category: DomainCategory,
    add: Int = 1,
) {
    if (increment(day, pkg, domain, add) == 0) upsert(DomainStat(day, pkg, domain, category, add))
}
