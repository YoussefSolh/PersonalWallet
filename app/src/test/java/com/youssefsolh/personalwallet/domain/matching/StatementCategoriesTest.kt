package com.youssefsolh.personalwallet.domain.matching

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import kotlin.coroutines.cancellation.CancellationException

/** Which category a line that is missing would get. */
class StatementCategoriesTest {

    private fun line(index: Int, day: Long, change: String, text: String) = BankLine(index, day, BigDecimal(change), text)

    private fun past(description: String, category: String, time: Long = 0, type: TransactionType = TransactionType.EXPENSE) =
        PastEntry(type = type, description = description, categoryId = category, walletId = "w", amount = BigDecimal.ONE, timestamp = time, createdAt = time)

    private fun categories(lines: List<BankLine>, vararg past: PastEntry, onStep: () -> Unit = {}) =
        StatementCategories(DefaultCategories.getDefaultCategories(), { emptyMap() }, past.toList(), lines, onStep)

    @Test
    fun `the category of the last time, for the longest name that fits`() {
        val lines = listOf(line(0, 1, "-5", "CORNER BAKERY 4711"), line(1, 1, "-6", "CORNER BAKERY CAFE 4711"), line(2, 1, "-7", "UNKNOWN"), line(3, 1, "8", "UNKNOWN"))
        val suggested = categories(
            lines, past("Bakery", "expense_groceries", 1), past("Corner bakery cafe", "expense_coffee", 2), past("bakery", "expense_shopping", 3)
        )
        assertThat(lines.map { suggested.of(it, null) }).containsExactly("expense_shopping", "expense_coffee", "expense_other", "income_other").inOrder()
    }

    @Test
    fun `money back needs the same place, the same amount and an earlier day`() {
        val lines = listOf(
            line(0, 5, "-25.00", "SHOE SHOP"), line(1, 9, "25.0", "Shoe Shop"), line(2, 4, "25.00", "SHOE SHOP"), line(3, 9, "24.00", "SHOE SHOP"),
            line(4, 9, "25.00", "HAT SHOP")
        )
        val suggested = categories(lines)
        assertThat(lines.drop(1).map { suggested.of(it, null) }).containsExactly("income_refund", "income_other", "income_other", "income_other").inOrder()
    }

    @Test(timeout = 20_000)
    fun `many lines of one amount, and very long texts, take a moment and not minutes`() {
        val same = List(40_000) { line(it, 1, if (it % 2 == 0) "-1.00" else "1.00", "SHOP $it") }
        val refunds = categories(same)
        assertThat(same.count { refunds.of(it, null) == "income_refund" }).isEqualTo(0)

        val words = (1..2_500).joinToString(" ") { "word$it" }
        val long = List(3_000) { line(it, 1, "-1.00", "$it x $words") }
        val suggested = categories(long, *Array(3_000) { past("$it y $words", "expense_coffee") })
        long.forEach { suggested.of(it, null) }
    }

    @Test
    fun `it stops when nobody waits for it any more`() {
        val lines = List(100) { line(it, 1, "-1.00", "SHOP") }
        var steps = 0
        val suggested = categories(lines, past("Shop", "expense_coffee")) { if (++steps > 150) throw CancellationException() }
        assertThrows(CancellationException::class.java) { lines.forEach { suggested.of(it, null) } }
        assertThrows(CancellationException::class.java) {
            StatementMatcher(lines, listOf(OwnEntry("a", 1, BigDecimal("-1.00"))), onStep = { throw CancellationException() }).match()
        }
    }
}
