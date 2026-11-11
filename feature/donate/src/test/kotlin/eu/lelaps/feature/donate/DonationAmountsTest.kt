package eu.lelaps.feature.donate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DonationAmountsTest {
    @Test
    fun `whole euros from 1 to 100 are valid`() {
        assertEquals(1, DonationAmounts.parse("1"))
        assertEquals(25, DonationAmounts.parse(" 25 "))
        assertEquals(100, DonationAmounts.parse("100"))
    }

    @Test
    fun `empty, zero, too big, decimals and text are not valid`() {
        listOf("", "0", "101", "2.5", "2,50", "abc", "-3", "99999999999").forEach {
            assertNull(it, DonationAmounts.parse(it))
        }
    }

    @Test
    fun `each amount has its own Play product`() {
        assertEquals("donate_eur_5", DonationAmounts.productId(5))
        assertEquals(5, DonationAmounts.amountOf("donate_eur_5"))
        assertNull(DonationAmounts.amountOf("other"))
    }

    @Test
    fun `all product ids cover 1 to 100`() {
        val ids = DonationAmounts.allProductIds()
        assertEquals(100, ids.size)
        assertEquals("donate_eur_1", ids.first())
        assertEquals("donate_eur_100", ids.last())
    }
}
