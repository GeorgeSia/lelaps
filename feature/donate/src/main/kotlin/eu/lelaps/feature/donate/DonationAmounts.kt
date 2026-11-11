package eu.lelaps.feature.donate

/**
 * Donations go through Google Play billing (Play policy). Play needs a product per price,
 * so there is one consumable product per whole euro: `donate_eur_1` … `donate_eur_100`.
 * The user types any amount in that range. Nothing is unlocked.
 */
object DonationAmounts {
    const val MIN = 1
    const val MAX = 100
    private const val PREFIX = "donate_eur_"
    private const val MAX_DIGITS = 3

    val presets = listOf(2, 5, 10, 20, 50)

    fun parse(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty() || t.length > MAX_DIGITS || !t.all { it.isDigit() }) return null
        return t.toInt().takeIf { it in MIN..MAX }
    }

    fun productId(amount: Int): String = PREFIX + amount

    fun amountOf(productId: String): Int? =
        productId.removePrefix(PREFIX).takeIf {
            productId.startsWith(PREFIX)
        }?.toIntOrNull()

    fun allProductIds(): List<String> = (MIN..MAX).map(::productId)
}
