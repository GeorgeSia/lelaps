package eu.lelaps.server

import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** IP address text as bytes: 4 for IPv4 (also when written as IPv6, ::ffff:1.2.3.4), 16 for IPv6. */
object Ip {
    private const val MAX_TEXT = 45
    private const val MAX_OCTET = 255
    private val v4 = Regex("^(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}$")

    // Starts with a hex digit or ':' and has a ':', so Java reads it as an IPv6 literal and never looks up a name.
    private val v6 = Regex("^[0-9A-Fa-f:][0-9A-Fa-f:.]*$")

    fun parse(text: String): ByteArray? {
        val t = text.trim()
        return when {
            t.length > MAX_TEXT -> null
            v4.matches(t) ->
                t
                    .split('.')
                    .map { it.toInt() }
                    .takeIf { parts -> parts.all { it <= MAX_OCTET } }
                    ?.let { parts -> ByteArray(parts.size) { parts[it].toByte() } }
            ':' in t && v6.matches(t) ->
                try {
                    InetAddress.getByName(t).address
                } catch (_: UnknownHostException) {
                    null
                }
            else -> null
        }
    }
}

/** An address or a range like 10.0.0.0/8 or fd00::/8. */
class IpRange private constructor(
    private val net: ByteArray,
    private val bits: Int,
) {
    fun contains(ip: ByteArray): Boolean {
        if (ip.size != net.size) return false
        val whole = bits / BYTE
        if ((0 until whole).any { ip[it] != net[it] }) return false
        val rest = bits % BYTE
        val mask = (BYTE_MASK shl (BYTE - rest)) and BYTE_MASK
        return rest == 0 || (ip[whole].toInt() and mask) == (net[whole].toInt() and mask)
    }

    companion object {
        private const val BYTE = 8
        private const val BYTE_MASK = 0xff
        private val prefix = Regex("^[0-9]{1,3}$")

        /** "172.16.0.0/12, ::1"; empty or "none" = no proxy. Null when an entry is not an address or a range. */
        fun parseList(text: String): List<IpRange>? {
            val entries = text.split(',', ' ', '\t', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            if (entries == listOf("none")) return emptyList()
            return entries.map { parse(it) ?: return null }
        }

        /** A range must leave some bits fixed: "/0" would trust every address. */
        fun parse(entry: String): IpRange? {
            val parts = entry.split('/', limit = 2)
            val net = Ip.parse(parts[0]) ?: return null
            val size = net.size * BYTE
            val bits =
                when {
                    parts.size == 1 -> size
                    prefix.matches(parts[1]) -> parts[1].toInt()
                    else -> return null
                }
            return if (bits in 1..size) IpRange(net, bits) else null
        }
    }
}

/**
 * The network a request comes from, for the limits in [Guard]. Behind the HTTPS proxy (Caddy) the connection comes
 * from the proxy, which names the real sender in X-Forwarded-For. That header counts only when the connection comes
 * from a trusted proxy (anyone can write it): read from the right, the first address that is not a trusted proxy is
 * the sender. IPv6 senders count by their /64 network (one home or one phone).
 */
class SenderNetworks(
    private val trusted: List<IpRange>,
) {
    fun of(
        peer: String,
        forwardedFor: String?,
    ): String {
        var sender = peer
        if (forwardedFor != null && isTrusted(peer)) {
            for (hop in forwardedFor.split(',').asReversed().map { it.trim() }) {
                if (Ip.parse(hop) == null) break
                sender = hop
                if (!isTrusted(hop)) break
            }
        }
        val bytes = Ip.parse(sender) ?: return sender
        return if (bytes.size == IPV4) {
            bytes.joinToString(".") { (it.toInt() and BYTE_MASK).toString() }
        } else {
            bytes.copyOf(IPV6_NETWORK).joinToString("") { "%02x".format(it) } + "::/64"
        }
    }

    private fun isTrusted(ip: String): Boolean {
        val bytes = Ip.parse(ip) ?: return false
        return trusted.any { it.contains(bytes) }
    }

    private companion object {
        const val IPV4 = 4
        const val IPV6_NETWORK = 8
        const val BYTE_MASK = 0xff
    }
}

data class GuardLimits(
    /** Play Integrity checks per network per hour. */
    val checksPerHour: Int = 20,
    /** Play Integrity checks per UTC day for everyone together; Google allows 10,000 a day unless raised. */
    val checksPerDay: Int = 8_000,
    /** Checked reports per network per UTC day. */
    val reportsPerDay: Int = 20,
    /** Reports of one number from one network count as one phone per UTC day. Off only for local tests. */
    val onePhonePerNetwork: Boolean = true,
    /** Networks remembered at once; beyond that, new networks wait (memory stays small during a flood). */
    val maxNetworks: Int = 100_000,
)

enum class CheckGate { GO, BUSY, REPLAY, NO_BUDGET }

enum class ReportGate { STORE, SKIP, BUSY }

/**
 * Limits that keep nothing on disk: the server stores no IP addresses. Networks and numbers are held in memory only,
 * as keyed codes under a random key that is made at start and replaced every UTC day, when all of it is forgotten.
 * - Before Play Integrity, so floods cannot use up Google's daily quota of checks: [GuardLimits.checksPerHour] per
 *   network, each token once, and [GuardLimits.checksPerDay] for everyone together.
 * - After it: [GuardLimits.reportsPerDay] per network, and one phone per network per number per day. The app ID is
 *   made on the phone, so one installation can send reports under new IDs; from one network they count once.
 *   One phone that changes network for each new ID (or waits a day) still counts again: closing that needs an
 *   identity that Play Integrity checks (device recall), not only this server.
 */
class Guard(
    private val clock: Clock,
    private val limits: GuardLimits = GuardLimits(),
    private val random: SecureRandom = SecureRandom(),
) {
    private var day = Long.MIN_VALUE
    private var hour = Long.MIN_VALUE
    private var mac = newMac()
    private var checksToday = 0
    private var budgetNoted = false
    private val checksThisHour = HashMap<String, Int>()
    private val reportsToday = HashMap<String, Int>()
    private val phoneOfNumber = HashMap<String, String>()
    private val tokensSeen = LinkedHashMap<String, Long>() // token code -> forget after; oldest first

    @Synchronized
    fun admitCheck(
        network: String,
        token: String,
    ): CheckGate {
        val now = roll()
        if (!count(checksThisHour, code(network), limits.checksPerHour)) return CheckGate.BUSY
        val seen = sha256(token)
        val iterator = tokensSeen.entries.iterator()
        while (iterator.hasNext() && iterator.next().value <= now) iterator.remove()
        return when {
            seen in tokensSeen -> CheckGate.REPLAY
            checksToday >= limits.checksPerDay -> {
                if (!budgetNoted) Log.w(TAG, "daily Play Integrity budget used up")
                budgetNoted = true
                CheckGate.NO_BUDGET
            }
            else -> {
                checksToday++
                tokensSeen[seen] = now + REPLAY_MS
                CheckGate.GO
            }
        }
    }

    @Synchronized
    fun admitReport(
        network: String,
        number: String,
        reporter: String,
    ): ReportGate {
        roll()
        if (!count(reportsToday, code(network), limits.reportsPerDay)) return ReportGate.BUSY
        if (!limits.onePhonePerNetwork) return ReportGate.STORE
        val first = phoneOfNumber.getOrPut(code("$network|$number")) { reporter }
        return if (first == reporter) ReportGate.STORE else ReportGate.SKIP
    }

    /** Adds one to [key] unless it reached [limit], or it is new and the table is full. */
    private fun count(
        table: HashMap<String, Int>,
        key: String,
        limit: Int,
    ): Boolean {
        val n = table[key] ?: 0
        if (n >= limit || (n == 0 && table.size >= limits.maxNetworks)) return false
        table[key] = n + 1
        return true
    }

    private fun roll(): Long {
        val now = clock.nowMillis()
        if (Math.floorDiv(now, DAY_MS) != day) {
            day = Math.floorDiv(now, DAY_MS)
            mac = newMac()
            checksToday = 0
            budgetNoted = false
            reportsToday.clear()
            phoneOfNumber.clear()
            checksThisHour.clear()
        }
        if (Math.floorDiv(now, HOUR_MS) != hour) {
            hour = Math.floorDiv(now, HOUR_MS)
            checksThisHour.clear()
        }
        return now
    }

    private fun code(text: String): String = mac.doFinal(text.encodeToByteArray()).copyOf(CODE_BYTES).hex()

    private fun newMac(): Mac =
        Mac.getInstance(HMAC).apply { init(SecretKeySpec(ByteArray(KEY_BYTES).also(random::nextBytes), HMAC)) }

    private companion object {
        const val TAG = "Guard"
        const val HMAC = "HmacSHA256"
        const val KEY_BYTES = 32
        const val CODE_BYTES = 16
        const val HOUR_MS = 60L * 60 * 1000
        const val DAY_MS = 24 * HOUR_MS

        // A token passes the age check for at most this long after the server first sees it (clock skew included).
        const val REPLAY_MS = 2 * IntegrityRules.MAX_AGE_MS

        fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).hex()

        fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
    }
}
