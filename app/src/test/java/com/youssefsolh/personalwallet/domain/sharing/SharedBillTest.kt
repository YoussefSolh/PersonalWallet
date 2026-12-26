package com.youssefsolh.personalwallet.domain.sharing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.MathContext

class SharedBillTest {

    private fun equally(total: String, decimals: Int, vararg names: String) =
        divideByShares(BigDecimal(total), decimals, myShares = 1, friends = names.map { FriendShares(it) })

    private fun DividedBill.amounts() = friends.map { it.amount.toPlainString() }

    @Test
    fun `sixty for four is fifteen for each`() {
        val bill = equally("60.00", 2, "Anna", "Ben", "Cem")
        assertEquals(listOf("15.00", "15.00", "15.00"), bill.amounts())
        assertEquals("15.00", bill.mine.toPlainString())
        assertNull(bill.problem)
    }

    @Test
    fun `whoever has paid takes the cent that is left over`() {
        val bill = equally("10.00", 2, "Anna", "Ben")
        assertEquals(listOf("3.33", "3.33"), bill.amounts())
        assertEquals("3.34", bill.mine.toPlainString())
    }

    @Test
    fun `a part is never rounded up`() {
        assertEquals(listOf("6.66", "6.66"), equally("20.00", 2, "Anna", "Ben").amounts())
        assertEquals("6.66", myPartOf(BigDecimal("20.00"), 2, people = 3).toPlainString())
    }

    @Test
    fun `yen have no decimals and dinars have three`() {
        val yen = equally("1000", 0, "Anna", "Ben")
        assertEquals(listOf("333", "333"), yen.amounts())
        assertEquals("334", yen.mine.toPlainString())
        val dinars = equally("10.000", 3, "Anna", "Ben")
        assertEquals(listOf("3.333", "3.333"), dinars.amounts())
        assertEquals("3.334", dinars.mine.toPlainString())
    }

    @Test
    fun `more decimals than the currency has stay with the user`() {
        val bill = equally("10.005", 2, "Anna")
        assertEquals(listOf("5.00"), bill.amounts())
        assertEquals("5.005", bill.mine.toPlainString())
    }

    @Test
    fun `a family has as many shares as people`() {
        val friends = listOf(FriendShares("Anna", 3), FriendShares("Ben", 1))
        val bill = divideByShares(BigDecimal("60.00"), 2, myShares = 2, friends = friends)
        assertEquals(listOf("30.00", "10.00"), bill.amounts())
        assertEquals("20.00", bill.mine.toPlainString())
    }

    @Test
    fun `with amounts the user has the rest`() {
        val friends = listOf(FriendPart("Anna", BigDecimal("12.50")), FriendPart("Ben", BigDecimal("20.00")))
        val bill = divideByAmounts(BigDecimal("60.00"), friends)
        assertEquals("27.50", bill.mine.toPlainString())
        assertNull(bill.problem)
    }

    @Test
    fun `one name twice is one person with both parts`() {
        val bill = equally("30.00", 2, "Anna", " anna ")
        assertEquals(listOf(FriendPart("Anna", BigDecimal("20.00"))), bill.friends)
        assertEquals("10.00", bill.mine.toPlainString())
    }

    @Test
    fun `nobody else is no bill to divide`() {
        assertEquals(BillProblem.NOBODY_ELSE, equally("30.00", 2).problem)
        assertEquals("30.00", equally("30.00", 2).mine.toPlainString())
    }

    @Test
    fun `everybody needs a name and a part`() {
        assertEquals(BillProblem.NAME_MISSING, equally("30.00", 2, "Anna", " ").problem)
        assertEquals(BillProblem.FRIEND_HAS_NOTHING, equally("0.02", 2, "Anna", "Ben").problem)
        fun withAnna(amount: String) = divideByAmounts(BigDecimal("30.00"), listOf(FriendPart("Anna", BigDecimal(amount)))).problem
        assertEquals(BillProblem.NOTHING_FOR_ME, withAnna("30.00"))
        assertEquals(BillProblem.MORE_THAN_TOTAL, withAnna("30.01"))
    }

    @Test
    fun `the parts are the total for every number of people and decimals`() {
        for (decimals in 0..4) for (count in 1..MAX_FRIENDS) for (units in listOf(1L, 7L, 100L, 9_999L, 123_456_789L)) {
            val total = BigDecimal.valueOf(units, decimals)
            val friends = (1..count).map { FriendShares("Friend $it", shares = 1 + it % 4) }
            val bill = divideByShares(total, decimals, myShares = 2, friends = friends)
            val sum = bill.friends.fold(bill.mine) { sum, friend -> sum + friend.amount }
            assertEquals(0, sum.compareTo(total))
            // At least the exact part, and less than one unit more for each friend
            val exact = (total * BigDecimal(2)).divide(BigDecimal(2 + friends.sumOf { it.shares }), MathContext.DECIMAL128)
            val more = bill.mine - exact
            assertTrue("$total for $count: $more", more > BigDecimal("-1e-20") && more < BigDecimal.valueOf(count.toLong(), decimals))
        }
    }

    @Test
    fun `parts in categories get smaller together`() {
        fun scaled(whole: String, vararg parts: String) =
            parts.map(::BigDecimal).inProportionTo(BigDecimal(whole), 2).map { it.toPlainString() }
        assertEquals(listOf("10.00", "5.00"), scaled("15.00", "40.00", "20.00"))
        assertEquals(listOf("3.33", "3.34", "3.33"), scaled("10.00", "20.00", "20.00", "20.00"))
        assertEquals(listOf("0.01", "0.00"), scaled("0.01", "20.00", "10.00"))
    }
}
