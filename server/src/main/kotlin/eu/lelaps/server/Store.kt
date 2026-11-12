package eu.lelaps.server

import eu.lelaps.core.community.Reason
import eu.lelaps.core.community.ReportRequest
import eu.lelaps.core.community.StoredReport
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The server keeps only a keyed code of each phone's random app ID (HMAC-SHA256 with a server secret). */
class ReporterKeys(
    secret: ByteArray,
) {
    private val key = SecretKeySpec(secret, "HmacSHA256")

    fun key(appId: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(appId.encodeToByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/** A stored report plus the reporting phone's country (for the "calls from abroad" lists). */
data class Row(
    val report: StoredReport,
    val country: String,
)

/**
 * SQLite store. One row per (number, phone): a phone's newer report replaces its older one.
 * Stored: number, phone key, reason, company name, phone country, time. Nothing else.
 */
class Store private constructor(
    private val db: Connection,
) : Closeable {
    @Synchronized
    fun add(
        r: ReportRequest,
        reporter: String,
        at: Long,
    ) {
        db
            .prepareStatement(
                "INSERT OR REPLACE INTO reports(number, reporter, reason, company, country, at) VALUES (?,?,?,?,?,?)",
            ).use {
                it.setString(1, r.number)
                it.setString(2, reporter)
                it.setInt(3, r.reason.code)
                it.setString(4, r.company)
                it.setString(5, r.country)
                it.setLong(6, at)
                it.executeUpdate()
            }
        r.company?.let { name ->
            db.prepareStatement("INSERT OR IGNORE INTO names(key, name, status, first_seen) VALUES (?,?,?,?)").use {
                it.setString(1, name.lowercase())
                it.setString(2, name)
                it.setString(3, PENDING)
                it.setLong(4, at)
                it.executeUpdate()
            }
        }
    }

    @Synchronized
    fun countSince(
        reporter: String,
        since: Long,
    ): Int =
        db.prepareStatement("SELECT COUNT(*) FROM reports WHERE reporter = ? AND at > ?").use {
            it.setString(1, reporter)
            it.setLong(2, since)
            it.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }

    @Synchronized
    fun reportsSince(since: Long): Map<String, List<Row>> =
        db.prepareStatement("SELECT number, reporter, reason, company, country, at FROM reports WHERE at > ?").use {
            it.setLong(1, since)
            it.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        val reason = Reason.ofCode(rs.getInt("reason")) ?: continue
                        add(
                            rs.getString("number") to
                                Row(
                                    StoredReport(
                                        rs.getString("reporter"),
                                        reason,
                                        rs.getString("company"),
                                        rs.getLong("at"),
                                    ),
                                    rs.getString("country"),
                                ),
                        )
                    }
                }.groupBy({ it.first }, { it.second })
            }
        }

    @Synchronized
    fun names(status: String): List<String> =
        db.prepareStatement("SELECT name FROM names WHERE status = ? ORDER BY first_seen").use {
            it.setString(1, status)
            it.executeQuery().use { rs -> rs.strings() }
        }

    @Synchronized
    fun setNameStatus(
        name: String,
        status: String,
    ): Boolean =
        db.prepareStatement("UPDATE names SET status = ? WHERE key = ?").use {
            it.setString(1, status)
            it.setString(2, name.trim().lowercase())
            it.executeUpdate() > 0
        }

    fun approvedNames(): Set<String> = names(APPROVED).toSet()

    /** Owner asked for removal: delete its reports and never list it again. */
    @Synchronized
    fun protect(
        number: String,
        at: Long,
    ) {
        db.prepareStatement("INSERT OR REPLACE INTO protected(number, added) VALUES (?,?)").use {
            it.setString(1, number)
            it.setLong(2, at)
            it.executeUpdate()
        }
        db.prepareStatement("DELETE FROM reports WHERE number = ?").use {
            it.setString(1, number)
            it.executeUpdate()
        }
    }

    @Synchronized
    fun protectedNumbers(): Set<String> =
        db.createStatement().use { st -> st.executeQuery("SELECT number FROM protected").use { it.strings().toSet() } }

    /** Deletes reports older than [before] (1-year rule). */
    @Synchronized
    fun purge(before: Long): Int =
        db.prepareStatement("DELETE FROM reports WHERE at <= ?").use {
            it.setLong(1, before)
            it.executeUpdate()
        }

    @Synchronized
    override fun close() = db.close()

    companion object {
        const val PENDING = "pending"
        const val APPROVED = "approved"
        const val REJECTED = "rejected"

        fun open(file: File): Store {
            file.absoluteFile.parentFile?.mkdirs()
            val db = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
            db.createStatement().use { st ->
                st.execute("PRAGMA journal_mode=WAL")
                st.execute(
                    "CREATE TABLE IF NOT EXISTS reports(number TEXT NOT NULL, reporter TEXT NOT NULL, " +
                        "reason INTEGER NOT NULL, company TEXT, country TEXT NOT NULL, at INTEGER NOT NULL, " +
                        "PRIMARY KEY(number, reporter))",
                )
                st.execute("CREATE INDEX IF NOT EXISTS reports_reporter_at ON reports(reporter, at)")
                st.execute("CREATE INDEX IF NOT EXISTS reports_at ON reports(at)")
                st.execute(
                    "CREATE TABLE IF NOT EXISTS names(key TEXT PRIMARY KEY, name TEXT NOT NULL, " +
                        "status TEXT NOT NULL, first_seen INTEGER NOT NULL)",
                )
                st.execute("CREATE TABLE IF NOT EXISTS protected(number TEXT PRIMARY KEY, added INTEGER NOT NULL)")
            }
            return Store(db)
        }

        private fun ResultSet.strings(): List<String> =
            buildList {
                while (next()) add(getString(1))
            }
    }
}
