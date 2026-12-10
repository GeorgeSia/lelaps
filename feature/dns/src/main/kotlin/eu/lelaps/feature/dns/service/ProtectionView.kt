package eu.lelaps.feature.dns.service

/**
 * What the user sees for website protection. One rule for Home, the Quick Settings tile and the notice,
 * so none of them says "protected" when the filter is not really running (QA B21).
 */
enum class ProtectionView {
    /** Filter running and blocking. */
    ON,

    /** Paused for a few minutes: the VPN is closed, nothing is checked. */
    PAUSED,

    /** The user turned website protection off. */
    OFF,

    /** The user wants protection, but it is not working (other app took the slot, no permission, Private DNS…). */
    NEEDS_ACTION,
    ;

    companion object {
        fun of(
            status: DnsStatus,
            enabled: Boolean,
            pausedUntil: Long,
            now: Long,
        ): ProtectionView =
            when {
                !enabled -> OFF
                status == DnsStatus.PAUSED && pausedUntil > now -> PAUSED
                status == DnsStatus.RUNNING || status == DnsStatus.PAUSED -> ON
                else -> NEEDS_ACTION
            }
    }
}

/**
 * "Pause 5 min" really disconnects: the VPN closes during the pause and a new one opens after it.
 * Keeping the VPN up and only letting queries through was not enough. Android kept the DNS answers
 * from the pause, so a dangerous site opened then stayed reachable after protection came back.
 * A new VPN network starts with an empty DNS cache.
 */
object PauseRule {
    enum class Tunnel { OPEN, CLOSE, KEEP }

    fun tunnel(
        pausedUntil: Long,
        now: Long,
        tunnelUp: Boolean,
        status: DnsStatus,
    ): Tunnel {
        val paused = pausedUntil > now
        return when {
            paused && tunnelUp -> Tunnel.CLOSE
            // Only a pause we made ourselves is undone; a filter stopped for other reasons stays stopped.
            !paused && !tunnelUp && status == DnsStatus.PAUSED -> Tunnel.OPEN
            else -> Tunnel.KEEP
        }
    }
}

/** QA B20: Private DNS can be switched on or off while protection runs; follow it, not only at start. */
object PrivateDnsRule {
    /** New status, or null for no change. Pause and stopped states are not touched. */
    fun next(
        current: DnsStatus,
        strict: Boolean,
    ): DnsStatus? =
        when {
            current == DnsStatus.RUNNING && strict -> DnsStatus.PRIVATE_DNS
            current == DnsStatus.PRIVATE_DNS && !strict -> DnsStatus.RUNNING
            else -> null
        }
}

/**
 * Automatic starts (app opened, phone started, setting changed). QA B21: asking Android for the VPN
 * permission (`VpnService.prepare`) silently takes the slot back from another VPN app once the user has
 * allowed Lelaps before. So while another VPN app is active we never ask; only the user's own tap does.
 */
object AutoStart {
    sealed interface Decision {
        data object Start : Decision

        data class Show(
            val status: DnsStatus,
        ) : Decision

        data object Nothing : Decision
    }

    /** Right after Android took the slot, the other app's network may not be listed yet (QA B21 race). */
    private const val REVOKE_GRACE_MS = 15_000L

    fun justRevoked(
        revokedAt: Long,
        now: Long,
    ): Boolean = revokedAt > 0 && now - revokedAt in 0 until REVOKE_GRACE_MS

    fun decide(
        enabled: Boolean,
        otherVpnActive: Boolean,
        justRevoked: Boolean,
        hasConsent: () -> Boolean,
    ): Decision =
        when {
            !enabled -> Decision.Nothing
            otherVpnActive || justRevoked -> Decision.Show(DnsStatus.OTHER_VPN)
            hasConsent() -> Decision.Start
            else -> Decision.Show(DnsStatus.NEEDS_PERMISSION)
        }
}

/**
 * Phase 25: Lelaps never falls back to plain lookups. When a network with working internet blocks every encrypted
 * route, websites stop loading; the user is told once and can pause protection on this network only.
 */
object NetworkBlockRule {
    const val FAILURES_IN_ROW = 5

    fun next(
        status: DnsStatus,
        failuresInRow: Int,
        internetWorks: Boolean,
    ): DnsStatus? =
        when {
            status == DnsStatus.RUNNING && failuresInRow >= FAILURES_IN_ROW && internetWorks -> DnsStatus.NETWORK_BLOCKS
            status == DnsStatus.NETWORK_BLOCKS && failuresInRow == 0 -> DnsStatus.RUNNING
            else -> null
        }

    /** "Pause on this network" ends when the phone uses another network. */
    fun resume(
        pausedNetwork: String?,
        currentNetwork: String?,
    ): Boolean = pausedNetwork != null && currentNetwork != null && currentNetwork != pausedNetwork
}
