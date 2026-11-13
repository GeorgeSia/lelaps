package eu.lelaps.feature.donate

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.Outcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DonateMessage { THANKS, PENDING, CANCELLED, FAILED, UNAVAILABLE }

data class DonateState(
    val input: String = DonationAmounts.presets[1].toString(),
    val amount: Int? = DonationAmounts.presets[1],
    /** Price from Google Play (user's currency); null while loading or when Play is missing. */
    val price: String? = null,
    val busy: Boolean = false,
    val message: DonateMessage? = null,
    /** The user donated before (kept only on this phone). */
    val thanked: Boolean = false,
)

/** Only a "thank you" flag. No amount, name or payment data is kept. */
interface ThanksStore {
    var thanked: Boolean
}

class PrefsThanksStore
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
    ) : ThanksStore {
        private val prefs = context.getSharedPreferences("donate", Context.MODE_PRIVATE)
        override var thanked: Boolean
            get() = prefs.getBoolean(KEY, false)
            set(value) {
                prefs.edit { putBoolean(KEY, value) }
            }

        private companion object {
            const val KEY = "thanked"
        }
    }

@HiltViewModel
class DonateViewModel
    @Inject
    constructor(
        private val billing: DonationBilling,
        private val thanks: ThanksStore,
    ) : ViewModel() {
        private val ui = MutableStateFlow(DonateState(thanked = thanks.thanked))
        val state: StateFlow<DonateState> = ui.asStateFlow()
        private var priceJob: Job? = null

        init {
            viewModelScope.launch {
                billing.results.collect { r ->
                    if (r == DonationResult.THANKS || r == DonationResult.PENDING) thanks.thanked = true
                    ui.update { it.copy(busy = false, message = r.toMessage(), thanked = thanks.thanked) }
                }
            }
            loadPrice()
        }

        fun setInput(text: String) {
            // QA M2: keep what was typed. Dropping "." would turn 2.5 into 25 €.
            val clean = text.trim().take(MAX_INPUT)
            ui.update { it.copy(input = clean, amount = DonationAmounts.parse(clean), price = null, message = null) }
            loadPrice()
        }

        fun choose(amount: Int) = setInput(amount.toString())

        fun donate(activity: Activity) {
            val amount = ui.value.amount ?: return
            if (ui.value.busy) return
            ui.update { it.copy(busy = true, message = null) }
            viewModelScope.launch {
                when (billing.launch(activity, amount)) {
                    // The result comes from Google Play through billing.results.
                    is Outcome.Success -> Unit
                    is Outcome.Failure -> ui.update { it.copy(busy = false, message = DonateMessage.UNAVAILABLE) }
                }
            }
        }

        private fun loadPrice() {
            priceJob?.cancel()
            val amount = ui.value.amount ?: return
            priceJob =
                viewModelScope.launch {
                    delay(PRICE_DELAY_MS)
                    val price = (billing.price(amount) as? Outcome.Success)?.value
                    ui.update { if (it.amount == amount) it.copy(price = price) else it }
                }
        }

        private fun DonationResult.toMessage(): DonateMessage =
            when (this) {
                DonationResult.THANKS -> DonateMessage.THANKS
                DonationResult.PENDING -> DonateMessage.PENDING
                DonationResult.CANCELLED -> DonateMessage.CANCELLED
                DonationResult.FAILED -> DonateMessage.FAILED
            }

        private companion object {
            const val PRICE_DELAY_MS = 300L
            const val MAX_INPUT = 6
        }
    }
