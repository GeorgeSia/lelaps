package eu.lelaps.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.data.db.CommunityReport
import eu.lelaps.core.data.db.CommunityStatus
import eu.lelaps.core.data.db.DomainCategory
import eu.lelaps.core.data.db.EventKind
import eu.lelaps.core.data.db.LelapsDatabase
import eu.lelaps.core.data.db.ProtectionEvent
import eu.lelaps.core.data.db.ReportedNumber
import eu.lelaps.core.data.db.count
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: LelapsDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LelapsDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `event keeps reasons`() =
        runTest {
            db.events().insert(
                ProtectionEvent(
                    timeMillis = 10,
                    kind = EventKind.LINK,
                    level = RiskLevel.DANGER,
                    reasons = listOf(ReasonCode.LINK_ON_BLOCKLIST, ReasonCode.LINK_NEW_DOMAIN),
                    subject = "evil.example",
                ),
            )
            val e = db.events().recent().first().single()
            assertEquals(listOf(ReasonCode.LINK_ON_BLOCKLIST, ReasonCode.LINK_NEW_DOMAIN), e.reasons)
            assertEquals(RiskLevel.DANGER, e.level)
        }

    @Test
    fun `old events are deleted`() =
        runTest {
            db.events().insert(
                ProtectionEvent(
                    timeMillis = 1,
                    kind = EventKind.CALL,
                    level = RiskLevel.CAUTION,
                    reasons = emptyList(),
                    subject = "a",
                ),
            )
            db.events().insert(
                ProtectionEvent(
                    timeMillis = 100,
                    kind = EventKind.CALL,
                    level = RiskLevel.CAUTION,
                    reasons = emptyList(),
                    subject = "b",
                ),
            )
            assertEquals(1, db.events().deleteOlderThan(50))
            assertEquals("b", db.events().since(0).single().subject)
        }

    @Test
    fun `domain counts add up`() =
        runTest {
            val dao = db.domainStats()
            dao.count(20261110, "com.app", "tracker.example", DomainCategory.TRACKER)
            dao.count(20261110, "com.app", "tracker.example", DomainCategory.TRACKER, add = 4)
            assertEquals(5, dao.find(20261110, "com.app", "tracker.example")?.count)
        }

    @Test
    fun `reported number round trip`() =
        runTest {
            db.reportedNumbers().upsert(ReportedNumber("+306900000000", reportedAt = 5))
            assertEquals(5L, db.reportedNumbers().find("+306900000000")?.reportedAt)
            db.reportedNumbers().delete("+306900000000")
            assertNull(db.reportedNumbers().find("+306900000000"))
        }

    @Test
    fun `community report keeps its send state`() =
        runTest {
            val dao = db.communityReports()
            dao.upsert(CommunityReport("+306912345678", 0, null, 10, CommunityStatus.PENDING))
            dao.upsert(CommunityReport("+302101234567", 1, "Cosmote", 11, CommunityStatus.SENT))
            assertEquals(listOf("+306912345678"), dao.pending().map { it.number })
            dao.setStatus("+306912345678", CommunityStatus.SENT)
            assertEquals(emptyList<CommunityReport>(), dao.pending())
            assertEquals("Cosmote", dao.all().first().first { it.number == "+302101234567" }.company)
        }
}
