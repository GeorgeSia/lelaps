package eu.lelaps.tools.listbuilder

import eu.lelaps.core.lists.Domains

/**
 * Public suffixes and shared hosting (com.gr, co.uk, github.io, blogspot.com): names under which many unrelated
 * people own sites. One list entry for such a name, or for a name above one (amazonaws.com is above
 * s3.amazonaws.com), would block every site under it on all phones the next night (security check M7), so the
 * list builder never keeps one as an entry. Names under them still can be (phish.github.io).
 * The names are a compact choice in public-suffixes.txt (resources); the build fetches nothing for them.
 */
object PublicSuffixes {
    val names: Set<String> by lazy {
        val file = checkNotNull(PublicSuffixes::class.java.getResource(FILE)) { "$FILE is missing" }
        parse(file.readText())
    }

    /** [names] and every name above one of them ("windows.net" for "blob.core.windows.net"), never a bare TLD. */
    private val covered: Set<String> by lazy { names.flatMapTo(HashSet(), Domains::withParents) }

    /** True if the normalized [domain] is a public suffix or shared host, or a name above one. */
    fun covers(domain: String): Boolean = domain in covered

    /** One name per line; "//" starts a comment. A line that is not a clean domain name stops the build. */
    internal fun parse(text: String): Set<String> =
        text
            .lineSequence()
            .map { it.substringBefore("//").trim() }
            .filter { it.isNotEmpty() }
            .mapTo(LinkedHashSet()) { line -> requireNotNull(Domains.normalize(line)) { "$FILE: bad line \"$line\"" } }

    private const val FILE = "public-suffixes.txt"
}
