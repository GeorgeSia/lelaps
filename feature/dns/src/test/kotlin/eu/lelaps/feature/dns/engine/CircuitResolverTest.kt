package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CircuitResolverTest {
    @Test
    fun `skips failing primary after three failures until cool down ends`() =
        runTest {
            var time = 0L
            var primaryCalls = 0
            val r =
                CircuitResolver(
                    primary = {
                        primaryCalls++
                        Outcome.Failure(AppError.Network("blocked"))
                    },
                    next = { Outcome.Success(byteArrayOf(1)) },
                    coolDownMs = 1000,
                    now = { time },
                )
            repeat(5) { assertEquals(1, r.resolve(byteArrayOf()).getOrNull()?.size) }
            assertEquals(3, primaryCalls)
            time = 2000
            r.resolve(byteArrayOf())
            assertEquals(4, primaryCalls)
        }
}
