package eu.lelaps.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OutcomeTest {
    @Test
    fun `map changes success value`() {
        val result = Outcome.Success(2).map { it * 3 }
        assertEquals(6, result.getOrNull())
    }

    @Test
    fun `map keeps failure`() {
        val failure: Outcome<Int> = Outcome.Failure(AppError.NotFound("x"))
        assertNull(failure.map { it + 1 }.getOrNull())
    }

    @Test
    fun `outcomeOf maps IOException to Io error`() {
        val result = outcomeOf { throw IOException("disk") }
        assertTrue(result.errorOrNull() is AppError.Io)
    }

    @Test
    fun `outcomeOf maps IllegalArgumentException to Invalid error`() {
        val result = outcomeOf { require(false) { "bad" } }
        assertTrue(result.errorOrNull() is AppError.Invalid)
    }

    @Test(expected = kotlin.coroutines.cancellation.CancellationException::class)
    fun `outcomeOf rethrows cancellation`() {
        outcomeOf { throw kotlin.coroutines.cancellation.CancellationException() }
    }

    @Test
    fun `getOrElse uses fallback on failure`() {
        val failure: Outcome<String> = Outcome.Failure(AppError.Unavailable("x"))
        assertEquals("fallback", failure.getOrElse { "fallback" })
    }
}
