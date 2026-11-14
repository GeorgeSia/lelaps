package eu.lelaps.core.ui.status

import app.cash.turbine.test
import eu.lelaps.core.common.RiskLevel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PollingStatusTest {
    private val checks = AtomicInteger()

    /** Every check gives a new status, so none is skipped as "same as before". */
    private fun check() = ComponentStatus(RiskLevel.SAFE, checks.incrementAndGet())

    @Test
    fun `checks at once when collected`() =
        runBlocking {
            pollingStatus(everyMs = HOUR, refresh = MutableSharedFlow(), check = ::check).test {
                assertEquals(1, awaitItem().text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a refresh request checks again at once, without waiting for the next poll`() =
        runBlocking {
            val refresh = MutableSharedFlow<Unit>()
            pollingStatus(everyMs = HOUR, refresh = refresh, check = ::check).test {
                assertEquals(1, awaitItem().text)
                refresh.subscriptionCount.first { it > 0 }
                refresh.emit(Unit)
                assertEquals(2, awaitItem().text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
