package eu.lelaps.feature.dns.engine

import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.lists.BlockCategory
import eu.lelaps.core.lists.DomainMatcher
import java.io.IOException

/** Per-app rules (plan F2). UIDs, because the VPN sees UIDs. */
data class AppRules(
    val noInternetUids: Set<Int> = emptySet(),
    val trackersAllowedUids: Set<Int> = emptySet(),
)

data class FilterMode(
    /** Off or paused: everything is forwarded. */
    val active: Boolean = true,
    /** plan §5 "Dangerous link": true = block, false = only warn. */
    val blockThreats: Boolean = true,
)

enum class Decision { FORWARDED, BLOCKED, WARNED, FAILED }

/** What happened to one query. Used for the privacy report and alerts. No query is stored by default. */
data class FilterEvent(
    val uid: Int?,
    val domain: String,
    val decision: Decision,
    /** Null = not on any list. */
    val category: BlockCategory?,
    /** True if the app itself is cut off (F2). */
    val appBlocked: Boolean = false,
    /** True if the match came from a CNAME in the answer (3.17). */
    val viaCname: Boolean = false,
    /** The list entry that matched (the name or a parent), or null. */
    val entry: String? = null,
)

fun interface FilterListener {
    fun onEvent(event: FilterEvent)
}

/**
 * Core decision for one DNS query. Pure logic: no Android, easy to test.
 */
class DnsFilter(
    private val matcher: () -> DomainMatcher,
    private val appRules: () -> AppRules,
    private val mode: () -> FilterMode,
    private val upstream: () -> UpstreamResolver,
    private val listener: FilterListener,
) {
    suspend fun handle(
        query: ByteArray,
        uid: Int?,
    ): ByteArray? {
        val q =
            try {
                DnsMessage.parseQuestion(query)
            } catch (e: IOException) {
                Log.d(TAG, "bad query: ${e.message}")
                return null
            }
        val currentMode = mode()
        if (!currentMode.active) return forward(query, q, uid, null)

        val rules = appRules()
        if (uid != null && uid in rules.noInternetUids) {
            listener.onEvent(FilterEvent(uid, q.name, Decision.BLOCKED, null, appBlocked = true))
            return DnsMessage.blockedResponse(query, q)
        }

        val m = matcher()
        val match = m.match(q.name)
        if (match != null) {
            val decision = decide(match.category, uid, rules, currentMode)
            if (decision == Decision.BLOCKED) {
                listener.onEvent(FilterEvent(uid, q.name, Decision.BLOCKED, match.category, entry = match.entry))
                return DnsMessage.blockedResponse(query, q)
            }
            if (decision == Decision.WARNED) {
                listener.onEvent(FilterEvent(uid, q.name, Decision.WARNED, match.category, entry = match.entry))
                return forwardRaw(query, q, uid)
            }
        }
        return forward(query, q, uid, m.takeIf { match == null }, rules, currentMode)
    }

    private fun decide(
        category: BlockCategory,
        uid: Int?,
        rules: AppRules,
        mode: FilterMode,
    ): Decision =
        when (category) {
            BlockCategory.TRACKER ->
                if (uid != null && uid in rules.trackersAllowedUids) Decision.FORWARDED else Decision.BLOCKED
            BlockCategory.THREAT, BlockCategory.CUSTOM ->
                if (mode.blockThreats) Decision.BLOCKED else Decision.WARNED
            // Stopped even in warn mode: the user can tap "Open anyway" on the notice (Phase 30).
            BlockCategory.OWN_BLOCK, BlockCategory.HELD -> Decision.BLOCKED
            // Known spyware is never only a warning: nothing good comes from reaching it (Phase 32).
            BlockCategory.SPYWARE -> Decision.BLOCKED
        }

    private suspend fun forward(
        query: ByteArray,
        q: DnsMessage.Question,
        uid: Int?,
        cnameMatcher: DomainMatcher?,
        rules: AppRules = AppRules(),
        mode: FilterMode = FilterMode(),
    ): ByteArray {
        val answer =
            when (val r = upstream().resolve(query)) {
                is Outcome.Success -> r.value
                is Outcome.Failure -> {
                    Log.w(TAG, "upstream failed: ${r.error.message}", r.error.cause)
                    listener.onEvent(FilterEvent(uid, q.name, Decision.FAILED, null))
                    return DnsMessage.errorResponse(query, q, DnsMessage.RCODE_SERVFAIL)
                }
            }
        if (!matches(query, answer, q)) {
            listener.onEvent(FilterEvent(uid, q.name, Decision.FAILED, null))
            return DnsMessage.errorResponse(query, q, DnsMessage.RCODE_SERVFAIL)
        }
        if (cnameMatcher != null) {
            for (target in DnsMessage.cnameTargets(answer)) {
                val hit = cnameMatcher.match(target) ?: continue
                if (decide(hit.category, uid, rules, mode) == Decision.BLOCKED) {
                    listener.onEvent(
                        FilterEvent(uid, q.name, Decision.BLOCKED, hit.category, viaCname = true, entry = hit.entry),
                    )
                    return DnsMessage.blockedResponse(query, q)
                }
            }
        }
        listener.onEvent(FilterEvent(uid, q.name, Decision.FORWARDED, null))
        return answer
    }

    private suspend fun forwardRaw(
        query: ByteArray,
        q: DnsMessage.Question,
        uid: Int?,
    ): ByteArray =
        when (val r = upstream().resolve(query)) {
            is Outcome.Success -> r.value
            is Outcome.Failure -> {
                listener.onEvent(FilterEvent(uid, q.name, Decision.FAILED, null))
                DnsMessage.errorResponse(query, q, DnsMessage.RCODE_SERVFAIL)
            }
        }

    /** Answer must carry the same ID and question as the query (no spoofed or mixed-up answers). */
    private fun matches(
        query: ByteArray,
        answer: ByteArray,
        q: DnsMessage.Question,
    ): Boolean {
        if (answer.size < HEADER_SIZE || answer.size > MAX_ANSWER) return false
        if (answer[0] != query[0] || answer[1] != query[1]) return false
        return try {
            val a = DnsMessage.parseQuestion(answer)
            a.name == q.name && a.type == q.type
        } catch (_: IOException) {
            false
        }
    }

    private companion object {
        const val TAG = "DnsFilter"
        const val HEADER_SIZE = 12
        const val MAX_ANSWER = 16_384
    }
}
