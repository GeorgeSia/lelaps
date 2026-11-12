package eu.lelaps.feature.calls

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenProvider
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.AppError
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.common.ReasonCode
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.community.Reason
import eu.lelaps.core.community.ReportCheck
import eu.lelaps.core.community.ReportRequest
import eu.lelaps.core.data.community.CommunityConfig
import eu.lelaps.core.data.db.CommunityReport
import eu.lelaps.core.data.db.CommunityReportDao
import eu.lelaps.core.data.db.CommunityStatus
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.CallResponse
import eu.lelaps.core.data.settings.ResponseSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Which call setting applies (Settings: known scam / suspicious / unwanted call). */
object CallChoice {
    fun pick(
        verdict: Verdict,
        s: ResponseSettings,
    ): CallResponse =
        when {
            ReasonCode.CALL_SHARED_UNWANTED in verdict.reasons -> s.unwantedCall
            verdict.level == RiskLevel.DANGER -> s.knownScamCall
            else -> s.suspiciousCall
        }
}

/** What to do with a report after the server answered. */
enum class SendResult {
    SENT,
    REFUSED,
    LATER,
    ;

    companion object {
        private const val ACCEPTED = 202
        private const val BAD_REQUEST = 400
        private const val UNAUTHORIZED = 401

        fun of(httpCode: Int): SendResult =
            when (httpCode) {
                ACCEPTED -> SENT
                BAD_REQUEST, UNAUTHORIZED -> REFUSED
                else -> LATER
            }
    }
}

/** "Protect the community" rules on the phone (Phase 19a). */
object CommunityShare {
    /** Only numbers that really called this phone, and not already sent or being sent. */
    fun canShare(
        number: String,
        calledNumbers: Set<String>,
        status: CommunityStatus?,
    ): Boolean = number in calledNumbers && (status == null || status == CommunityStatus.FAILED)

    fun company(
        reason: Reason,
        typed: String?,
    ): String? = if (reason == Reason.COMPANY) typed?.let(ReportCheck::tidyName)?.ifEmpty { null } else null
}

/** Stores a shared report on the phone and starts sending it. */
@Singleton
class CommunityRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val dao: CommunityReportDao,
        private val rules: RulesProvider,
        private val config: CommunityConfig,
        private val clock: Clock,
    ) {
        val available: Boolean get() = config.enabled

        fun all() = dao.all()

        suspend fun share(
            number: String,
            reason: Reason,
            typedCompany: String?,
        ): Outcome<Unit> {
            val company = CommunityShare.company(reason, typedCompany)
            val check = ReportCheck.check(request(number, reason, company, rules.current().country))
            if (check is Outcome.Failure) return check
            dao.upsert(CommunityReport(number, reason.code, company, clock.nowMillis(), CommunityStatus.PENDING))
            CommunitySendWorker.enqueue(context)
            return Outcome.Success(Unit)
        }

        fun request(
            number: String,
            reason: Reason,
            company: String?,
            country: String,
        ) = ReportRequest(number, reason, company, country.uppercase(), appId())

        /** Random ID made on this phone, not linked to the person. Lets the server count different phones. */
        @Synchronized
        private fun appId(): String {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return prefs.getString(KEY_APP_ID, null) ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(KEY_APP_ID, it).apply()
            }
        }

        private companion object {
            const val PREFS = "community"
            const val KEY_APP_ID = "app_id"
        }
    }

/** Play Integrity token for one report (or a test token in local test builds). */
@Singleton
class IntegrityTokens
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val config: CommunityConfig,
    ) {
        @Volatile
        private var provider: StandardIntegrityTokenProvider? = null

        suspend fun token(requestHash: String): Outcome<String> {
            if (config.localTest) return Outcome.Success("local-test:$requestHash")
            val p =
                provider ?: when (val prepared = prepare()) {
                    is Outcome.Success -> prepared.value.also { provider = it }
                    is Outcome.Failure -> return prepared
                }
            val result =
                p
                    .request(StandardIntegrityTokenRequest.builder().setRequestHash(requestHash).build())
                    .awaitOutcome()
            if (result is Outcome.Failure) provider = null
            return when (result) {
                is Outcome.Success -> Outcome.Success(result.value.token())
                is Outcome.Failure -> result
            }
        }

        private suspend fun prepare(): Outcome<StandardIntegrityTokenProvider> =
            IntegrityManagerFactory
                .createStandard(context)
                .prepareIntegrityToken(
                    PrepareIntegrityTokenRequest.builder().setCloudProjectNumber(config.cloudProjectNumber).build(),
                ).awaitOutcome()
    }

private suspend fun <T> Task<T>.awaitOutcome(): Outcome<T> =
    suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(Outcome.Success(it)) }
        addOnFailureListener {
            cont.resume(Outcome.Failure(AppError.Unavailable("integrity: ${it.javaClass.simpleName}")))
        }
    }

/** Sends waiting reports when there is internet; retries later on temporary problems. */
@HiltWorker
class CommunitySendWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val dao: CommunityReportDao,
        private val repo: CommunityRepository,
        private val tokens: IntegrityTokens,
        private val rules: RulesProvider,
        private val config: CommunityConfig,
        private val client: OkHttpClient,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!config.enabled) return Result.success()
            val country = rules.current().country
            var retry = false
            dao.pending().forEach { row ->
                val reason =
                    Reason.ofCode(row.reason) ?: return@forEach dao.setStatus(row.number, CommunityStatus.FAILED)
                val request = repo.request(row.number, reason, row.company, country)
                val result =
                    when (val t = tokens.token(request.requestHash())) {
                        is Outcome.Success -> send(request, t.value)
                        is Outcome.Failure -> {
                            Log.w(TAG, "no integrity token: ${t.error.message}")
                            SendResult.LATER
                        }
                    }
                when (result) {
                    SendResult.SENT -> dao.setStatus(row.number, CommunityStatus.SENT)
                    SendResult.REFUSED -> dao.setStatus(row.number, CommunityStatus.FAILED)
                    SendResult.LATER -> retry = true
                }
            }
            return when {
                !retry -> Result.success()
                runAttemptCount >= MAX_ATTEMPTS -> {
                    dao.pending().forEach { dao.setStatus(it.number, CommunityStatus.FAILED) }
                    Result.success()
                }
                else -> Result.retry()
            }
        }

        private fun send(
            request: ReportRequest,
            token: String,
        ): SendResult =
            try {
                val body = Json.encodeToString(ReportRequest.serializer(), request).toRequestBody(JSON)
                val http =
                    Request
                        .Builder()
                        .url(config.baseUrl + "v1/reports")
                        .header("X-Integrity-Token", token)
                        .post(body)
                        .build()
                client.newCall(http).execute().use { SendResult.of(it.code) }.also {
                    if (it != SendResult.SENT) Log.w(TAG, "report not accepted: $it")
                }
            } catch (e: IOException) {
                Log.w(TAG, "report send failed", e)
                SendResult.LATER
            }

        companion object {
            private const val TAG = "Community"
            private const val WORK = "community-send"
            private const val MAX_ATTEMPTS = 8
            private val JSON = "application/json".toMediaType()

            fun enqueue(context: Context) {
                val request =
                    OneTimeWorkRequestBuilder<CommunitySendWorker>()
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                        .build()
                WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }

            private const val BACKOFF_MINUTES = 1L
        }
    }
