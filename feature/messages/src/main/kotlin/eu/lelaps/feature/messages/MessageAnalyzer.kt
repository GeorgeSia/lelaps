package eu.lelaps.feature.messages

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Verdict
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.rules.Rules
import eu.lelaps.core.data.rules.RulesProvider
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.core.link.HttpShortLinkExpander
import eu.lelaps.core.link.LinkChecker
import eu.lelaps.core.link.LinkContext
import eu.lelaps.core.link.LinkResult
import eu.lelaps.core.rules.Brand
import eu.lelaps.core.text.AiResult
import eu.lelaps.core.text.AiTextClassifier
import eu.lelaps.core.text.MessageCheck
import eu.lelaps.core.text.SenderCheck
import eu.lelaps.core.text.TextRules
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

data class Analysis(
    val verdict: Verdict,
    val links: List<LinkResult>,
    /** The company a risky message claims to be from (Phase 23.4). */
    val company: Brand? = null,
)

/**
 * plan F7 + F9 + F10 + F11: checks a message or a link. Everything runs on the phone.
 * Only short links leave the phone, and only for a check the user starts with the tick in Check (security
 * check M5: incoming messages never open them, or the sender would learn the number is live).
 */
@Singleton
class MessageAnalyzer
    @Inject
    constructor(
        private val rules: RulesProvider,
        private val lists: ListStore,
        private val settings: SettingsRepository,
        private val ai: GeminiNanoClassifier,
        client: OkHttpClient,
    ) {
        private val expander =
            HttpShortLinkExpander(client, isShortener = { host ->
                val snap = lists.snapshot.value
                rules.rules.value?.global?.shortenerDomains.orEmpty().contains(host) ||
                    snap.shorteners.match(host) != null
            })

        private class PackRules(
            val key: String,
            val text: TextRules,
            val sender: SenderCheck,
        )

        @Volatile private var cached: PackRules? = null

        private suspend fun packRules(): PackRules {
            val r = rules.current()
            val key = packKey(r)
            cached?.let { if (it.key == key) return it }
            val p =
                PackRules(
                    key,
                    TextRules(r.region?.scamPatterns.orEmpty() + r.global?.scamPatterns.orEmpty()),
                    SenderCheck(r.region?.brands.orEmpty() + r.global?.brands.orEmpty()),
                )
            cached = p
            return p
        }

        private suspend fun linkContext(): LinkContext {
            val r = rules.current()
            val snap = lists.snapshot.value
            return LinkContext(
                // A link to a known spyware server is as dangerous as a scam site (Phase 32).
                threats = snap.threats or snap.spyware,
                newDomains = snap.newDomains,
                shorteners = snap.shorteners,
                shortenerNames = r.global?.shortenerDomains.orEmpty().toSet(),
                brands = r.region?.brands.orEmpty() + r.global?.brands.orEmpty(),
                riskyTlds = r.global?.riskyTlds.orEmpty().toSet(),
            )
        }

        /**
         * [sender] is the name or number shown in the message notification; null when the user pasted text.
         * [allowExpand]: open short links to see where they lead; only for a check the user asked for.
         */
        suspend fun analyze(
            text: String,
            allowExpand: Boolean = false,
            sender: String? = null,
        ): Analysis {
            val s = settings.current()
            val ctx = linkContext()
            val pack = packRules()
            val check =
                MessageCheck(
                    links = LinkChecker({ ctx }, if (allowExpand) expander else null),
                    text = pack.text,
                    sender = pack.sender,
                    model = lists.snapshot.value.textModel,
                    homeCountry = rules.current().country,
                )
            val timedAi = AiTextClassifier { withTimeoutOrNull(AI_TOTAL_MS) { ai.classify(it) } }
            val result = check.check(text, sender, if (s.aiTextCheck) timedAi else null)
            return Analysis(result.verdict, result.links, result.company)
        }

        /** Company with an official number for a saved suspicious message (sender name first, then text). */
        suspend fun companyWithPhone(
            sender: String,
            text: String,
        ): Brand? {
            val check = packRules().sender
            val company = check.claimedBrand(sender, "") ?: check.claimedBrand(null, text)
            return company?.takeIf { it.phone != null }
        }

        companion object {
            /** Whole AI step, including the model status check (AICore can hang on some phones). */
            private const val AI_TOTAL_MS = 5_000L

            /** Compiled patterns are reused only for the same country and pack versions (versions alone can match). */
            internal fun packKey(r: Rules): String = "${r.country}:${r.region?.version}:${r.global?.version}"
        }
    }

/**
 * plan F9: Gemini Nano through ML Kit GenAI (AICore). Only on supported phones; else returns null and
 * the pattern rules (F10) decide alone. The text never leaves the phone.
 */
@Singleton
class GeminiNanoClassifier
    @Inject
    constructor() : AiTextClassifier {
        @Volatile private var model: GenerativeModel? = null

        @Volatile private var unavailable = false

        /** Result for the settings screen. */
        suspend fun status(): Int =
            try {
                client().checkStatus()
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Log.i(TAG, "AI not available: ${e.javaClass.simpleName}")
                FeatureStatus.UNAVAILABLE
            }

        override suspend fun classify(text: String): AiResult? {
            if (unavailable) return null
            return try {
                val m = client()
                if (m.checkStatus() != FeatureStatus.AVAILABLE) {
                    // DOWNLOADABLE / DOWNLOADING: AICore loads the model in the background; try again later.
                    return null
                }
                val prompt = PROMPT + text.take(MAX_CHARS).replace("\"", "'") + "\"\nAnswer:"
                val response =
                    withTimeoutOrNull(TIMEOUT_MS) {
                        m.generateContent(
                            generateContentRequest(TextPart(prompt)) {
                                temperature = 0f
                                topK = 1
                                maxOutputTokens = MAX_TOKENS
                            },
                        )
                    } ?: return null
                parse(response.candidates.firstOrNull()?.text)
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Log.i(TAG, "AI check skipped: ${e.javaClass.simpleName}")
                if (e is UnsupportedOperationException || e is SecurityException) unavailable = true
                null
            }
        }

        private fun client(): GenerativeModel = model ?: Generation.getClient().also { model = it }

        companion object {
            private const val TAG = "GeminiNano"
            private const val TIMEOUT_MS = 4_000L
            private const val MAX_CHARS = 1_000
            private const val MAX_TOKENS = 4

            /** Multilingual prompt; answer is a single word so parsing stays simple. */
            private const val PROMPT =
                "You check text messages for scams (fake parcel fees, bank or tax messages, " +
                    "\"new number\" family messages, prizes, investment offers, requests for codes or card details). " +
                    "The message may be in Greek or English. Reply with exactly one word: SCAM, SUSPICIOUS or SAFE.\n" +
                    "Message: \""

            fun parse(answer: String?): AiResult? {
                val a = answer?.trim()?.uppercase() ?: return null
                return when {
                    a.startsWith("SCAM") -> AiResult(true, 0.9f)
                    a.startsWith("SUSPICIOUS") -> AiResult(true, 0.6f)
                    a.startsWith("SAFE") -> AiResult(false, 0.9f)
                    else -> null
                }
            }
        }
    }
