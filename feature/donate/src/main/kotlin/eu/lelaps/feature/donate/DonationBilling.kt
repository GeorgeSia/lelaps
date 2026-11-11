package eu.lelaps.feature.donate

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.DispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

enum class DonationResult { THANKS, PENDING, CANCELLED, FAILED }

/** Donations through Google Play billing. Nothing is unlocked; purchases are consumed so people can give again. */
interface DonationBilling {
    /** Price text from Google Play for this amount, in the user's currency. */
    suspend fun price(amount: Int): Outcome<String>

    /** Opens the Google Play payment sheet. The outcome arrives on [results]. */
    suspend fun launch(
        activity: Activity,
        amount: Int,
    ): Outcome<Unit>

    val results: Flow<DonationResult>
}

@Singleton
class PlayDonationBilling
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
        private val dispatchers: DispatcherProvider,
    ) : DonationBilling,
        PurchasesUpdatedListener {
        private val resultFlow = MutableSharedFlow<DonationResult>(extraBufferCapacity = RESULT_BUFFER)
        override val results: Flow<DonationResult> = resultFlow.asSharedFlow()

        private val client =
            BillingClient
                .newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build()
        private val connectLock = Mutex()
        private val details = ConcurrentHashMap<String, ProductDetails>()

        override suspend fun price(amount: Int): Outcome<String> {
            val d = productDetails(amount) ?: return Outcome.Failure(AppError.Unavailable("donation product"))
            val price = d.oneTimePurchaseOfferDetails?.formattedPrice
            return if (price != null) Outcome.Success(price) else Outcome.Failure(AppError.NotFound("price"))
        }

        override suspend fun launch(
            activity: Activity,
            amount: Int,
        ): Outcome<Unit> {
            val d = productDetails(amount) ?: return Outcome.Failure(AppError.Unavailable("donation product"))
            val params =
                BillingFlowParams
                    .newBuilder()
                    .setProductDetailsParamsList(
                        listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()),
                    ).build()
            val r = withContext(dispatchers.main) { client.launchBillingFlow(activity, params) }
            return if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                Outcome.Success(Unit)
            } else {
                Log.w(TAG, "payment sheet not opened: code ${r.responseCode}")
                Outcome.Failure(AppError.Unavailable("billing ${r.responseCode}"))
            }
        }

        override fun onPurchasesUpdated(
            result: BillingResult,
            purchases: MutableList<Purchase>?,
        ) {
            val code = result.responseCode
            val event =
                when {
                    code == BillingClient.BillingResponseCode.USER_CANCELED -> DonationResult.CANCELLED
                    code != BillingClient.BillingResponseCode.OK -> {
                        Log.w(TAG, "payment failed: code $code")
                        DonationResult.FAILED
                    }
                    else -> handle(purchases.orEmpty())
                }
            resultFlow.tryEmit(event)
        }

        /** Consumes paid donations. Pending ones (e.g. cash payment) are consumed later, when they complete. */
        private fun handle(purchases: List<Purchase>): DonationResult {
            var pending = false
            purchases.forEach { p ->
                when (p.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> consume(p)
                    Purchase.PurchaseState.PENDING -> pending = true
                    else -> Unit
                }
            }
            return if (pending) DonationResult.PENDING else DonationResult.THANKS
        }

        private fun consume(p: Purchase) {
            // Consuming also acknowledges; without it Google refunds the payment after 3 days.
            client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r, _ ->
                if (r.responseCode !=
                    BillingClient.BillingResponseCode.OK
                ) {
                    Log.w(TAG, "consume failed: code ${r.responseCode}")
                }
            }
        }

        private suspend fun ready(): Boolean =
            connectLock.withLock {
                if (client.isReady) return@withLock true
                val ok =
                    suspendCancellableCoroutine { cont ->
                        client.startConnection(
                            object : BillingClientStateListener {
                                override fun onBillingSetupFinished(result: BillingResult) {
                                    if (cont.isActive) {
                                        cont.resume(
                                            result.responseCode == BillingClient.BillingResponseCode.OK,
                                        )
                                    }
                                }

                                override fun onBillingServiceDisconnected() {
                                    // Auto reconnection is on; next call reconnects.
                                }
                            },
                        )
                    }
                if (ok) consumeLeftovers() else Log.w(TAG, "Google Play billing not available")
                ok
            }

        /** Donations paid while the app was closed (e.g. pending payments that completed). */
        private fun consumeLeftovers() {
            val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            client.queryPurchasesAsync(params) { r, list ->
                if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                    list.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }.forEach(::consume)
                }
            }
        }

        private suspend fun productDetails(amount: Int): ProductDetails? {
            val id = DonationAmounts.productId(amount)
            details[id]?.let { return it }
            if (!ready()) return null
            val params =
                QueryProductDetailsParams
                    .newBuilder()
                    .setProductList(
                        listOf(
                            QueryProductDetailsParams.Product
                                .newBuilder()
                                .setProductId(id)
                                .setProductType(BillingClient.ProductType.INAPP)
                                .build(),
                        ),
                    ).build()
            return suspendCancellableCoroutine { cont ->
                client.queryProductDetailsAsync(params) { r, result ->
                    val d =
                        if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                            result.productDetailsList.firstOrNull()
                        } else {
                            Log.w(TAG, "product query failed: code ${r.responseCode}")
                            null
                        }
                    d?.let { details[id] = it }
                    if (cont.isActive) cont.resume(d)
                }
            }
        }

        private companion object {
            const val TAG = "Donate"
            const val RESULT_BUFFER = 4
        }
    }
