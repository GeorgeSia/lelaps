package eu.lelaps.feature.donate

import android.app.Activity
import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Outcome
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DonateViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeBilling(
        var available: Boolean = true,
    ) : DonationBilling {
        val launched = mutableListOf<Int>()
        val flow = MutableSharedFlow<DonationResult>(extraBufferCapacity = 4)
        override val results = flow

        override suspend fun price(amount: Int): Outcome<String> =
            if (available) Outcome.Success("€$amount.00") else Outcome.Failure(AppError.Unavailable("x"))

        override suspend fun launch(
            activity: Activity,
            amount: Int,
        ): Outcome<Unit> {
            launched += amount
            return if (available) Outcome.Success(Unit) else Outcome.Failure(AppError.Unavailable("x"))
        }
    }

    private class FakeThanks : ThanksStore {
        override var thanked = false
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `typing an amount shows the Google Play price`() =
        runTest(dispatcher) {
            val vm = DonateViewModel(FakeBilling(), FakeThanks())
            vm.setInput("12")
            advanceUntilIdle()
            assertEquals(12, vm.state.value.amount)
            assertEquals("€12.00", vm.state.value.price)
        }

    @Test
    fun `invalid amount cannot be donated`() =
        runTest(dispatcher) {
            val billing = FakeBilling()
            val vm = DonateViewModel(billing, FakeThanks())
            vm.setInput("0")
            advanceUntilIdle()
            assertNull(vm.state.value.amount)
            vm.donate(mockk())
            advanceUntilIdle()
            assertTrue(billing.launched.isEmpty())
        }

    @Test
    fun `a decimal amount is refused, never turned into a bigger whole amount`() =
        runTest(dispatcher) {
            val vm = DonateViewModel(FakeBilling(), FakeThanks())
            listOf("2.5", "2,5", "1.00").forEach { typed ->
                vm.setInput(typed)
                advanceUntilIdle()
                assertEquals(typed, vm.state.value.input)
                assertNull(typed, vm.state.value.amount)
            }
        }

    @Test
    fun `successful donation says thank you and is remembered on the phone`() =
        runTest(dispatcher) {
            val billing = FakeBilling()
            val thanks = FakeThanks()
            val vm = DonateViewModel(billing, thanks)
            advanceUntilIdle()
            vm.donate(mockk())
            advanceUntilIdle()
            assertEquals(listOf(DonationAmounts.presets[1]), billing.launched)
            billing.flow.emit(DonationResult.THANKS)
            advanceUntilIdle()
            assertEquals(DonateMessage.THANKS, vm.state.value.message)
            assertTrue(thanks.thanked)
            assertFalse(vm.state.value.busy)
        }

    @Test
    fun `no Google Play - clear message`() =
        runTest(dispatcher) {
            val vm = DonateViewModel(FakeBilling(available = false), FakeThanks())
            advanceUntilIdle()
            assertNull(vm.state.value.price)
            vm.donate(mockk())
            advanceUntilIdle()
            assertEquals(DonateMessage.UNAVAILABLE, vm.state.value.message)
        }
}
