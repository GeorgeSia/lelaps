package eu.lelaps.core.lists

/** Why a domain is blocked. Order = priority (first match wins). HELD: a dangerous message's site (Phase 30). */
enum class BlockCategory { OWN_BLOCK, THREAT, HELD, CUSTOM, TRACKER }

data class DomainMatch(
    val category: BlockCategory,
    /** The list entry that matched (the domain or a parent). */
    val entry: String,
)

/**
 * Decides if a domain is blocked. Own allow list always wins (development-steps 3.15).
 */
class DomainMatcher(
    private val threats: DomainSet = DomainSet.EMPTY,
    private val trackers: DomainSet = DomainSet.EMPTY,
    private val custom: DomainSet = DomainSet.EMPTY,
    private val ownBlocked: DomainSet = DomainSet.EMPTY,
    private val ownAllowed: DomainSet = DomainSet.EMPTY,
    private val held: DomainSet = DomainSet.EMPTY,
    private val blockTrackers: Boolean = true,
) {
    fun match(rawDomain: String): DomainMatch? {
        val domain = Domains.normalize(rawDomain) ?: return null
        if (ownAllowed.match(domain) != null) return null
        ownBlocked.match(domain)?.let { return DomainMatch(BlockCategory.OWN_BLOCK, it) }
        threats.match(domain)?.let { return DomainMatch(BlockCategory.THREAT, it) }
        held.match(domain)?.let { return DomainMatch(BlockCategory.HELD, it) }
        custom.match(domain)?.let { return DomainMatch(BlockCategory.CUSTOM, it) }
        if (blockTrackers) trackers.match(domain)?.let { return DomainMatch(BlockCategory.TRACKER, it) }
        return null
    }

    fun isTracker(rawDomain: String): Boolean =
        Domains.normalize(rawDomain)?.let { trackers.match(it) != null } ?: false
}
