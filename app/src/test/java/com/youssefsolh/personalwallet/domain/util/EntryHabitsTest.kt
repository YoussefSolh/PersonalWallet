package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import org.junit.Test
import java.math.BigDecimal

class EntryHabitsTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    private fun entry(
        description: String,
        daysAgo: Int,
        category: String = "expense_food",
        amount: String = "5.00",
        wallet: String = "cash",
        type: TransactionType = EXPENSE,
        writtenDaysAgo: Int = daysAgo
    ) = PastEntry(type, description, category, wallet, BigDecimal(amount), now - daysAgo * day, now - writtenDaysAgo * day)

    private fun habits(vararg entries: PastEntry) = EntryHabits(entries.toList(), now)

    private val builtIn = DefaultCategories.getDefaultCategories().filter { it.type == EXPENSE }
    private val own = Category("own", "Climbing", "🧗", "#FFFFFF", EXPENSE, isCustom = true)

    @Test
    fun `someone who has written nothing down gets the categories most people need`() {
        assertThat(EntryHabits.NONE.favourites(builtIn + own).map { it.id }).containsExactly(
            "expense_groceries", "expense_food", "expense_transport", "expense_shopping", "expense_bills", "expense_health"
        ).inOrder()
        assertThat(EntryHabits.NONE.favourites(emptyList())).isEmpty()
    }

    @Test
    fun `the categories used most lately come first, and the rest is filled up`() {
        val habits = habits(
            entry("", 1, category = "own"), entry("", 2, category = "own"), entry("", 3, category = "own"),
            entry("", 1, category = "expense_pets"),
            // Often, but long ago
            *Array(6) { entry("", 200 + it, category = "expense_travel") }
        )

        assertThat(habits.favourites(builtIn + own).map { it.id }).containsExactly(
            "own", "expense_pets", "expense_travel", "expense_groceries", "expense_food", "expense_transport"
        ).inOrder()
    }

    @Test
    fun `the last wallet is the one of the entry that was written down last, not of the one with the latest date`() {
        val habits = habits(entry("Rent", daysAgo = -3, wallet = "bank", writtenDaysAgo = 5), entry("Tea", daysAgo = 9, writtenDaysAgo = 0))
        assertThat(habits.lastWalletId).isEqualTo("cash")
        assertThat(EntryHabits.NONE.lastWalletId).isNull()
    }

    @Test
    fun `what comes back often is suggested first, then what is recent, and no more than four`() {
        val habits = habits(
            entry("New bicycle", 0, amount = "800"),
            entry("Coffee", 1, amount = "3.50"), entry("Coffee", 2, amount = "3.50"), entry("Coffee", 3, amount = "3.50"),
            entry("Lunch", 1, amount = "9"), entry("Lunch", 5, amount = "11"),
            entry("Haircut", 40), entry("Old habit", 300), entry("Older habit", 400)
        )
        assertThat(habits.suggestions(EXPENSE).map { it.description })
            .containsExactly("Coffee", "Lunch", "New bicycle", "Haircut").inOrder()
        assertThat(habits.suggestions(INCOME)).isEmpty()
    }

    @Test
    fun `a suggestion has the usual amount, with the wallet and the category it was last used with`() {
        val coffee = habits(
            entry("coffee", 0, amount = "7.00", wallet = "card"),
            entry("Coffee", 1, amount = "3.50", wallet = "card", category = "expense_coffee"),
            entry("COFFEE", 2, amount = "3.5"), entry("Coffee", 3, amount = "3.50")
        ).suggestions(EXPENSE).single()
        assertThat(coffee.amount.compareTo(BigDecimal("3.50"))).isEqualTo(0)
        assertThat(coffee.walletId).isEqualTo("card")
        assertThat(coffee.categoryId).isEqualTo("expense_coffee")

        // Where the amount is a different one each time, the last one is as good as any
        val shop = habits(entry("Weekly shop", 1, amount = "81.20"), entry("Weekly shop", 8, amount = "64.05")).suggestions(EXPENSE).single()
        assertThat(shop.amount).isEqualTo(BigDecimal("81.20"))
    }

    @Test
    fun `without a description only an amount that came back is worth suggesting`() {
        val habits = habits(
            entry("", 1, category = "expense_transport", amount = "2.90"), entry("", 2, category = "expense_transport", amount = "2.9"),
            entry("", 1, category = "expense_groceries", amount = "31.17"), entry("  ", 2, category = "expense_groceries", amount = "12.40")
        )
        assertThat(habits.suggestions(EXPENSE).map { it.categoryId }).containsExactly("expense_transport")
    }

    @Test
    fun `a form opened from a wallet is offered what is usual in that wallet`() {
        val habits = habits(
            entry("Coffee", 0, amount = "4.00", wallet = "card"), entry("Coffee", 1, amount = "3.50"),
            entry("Parking", 0, wallet = "card")
        )
        val inCash = habits.suggestions(EXPENSE, walletId = "cash").single()
        assertThat(inCash.description).isEqualTo("Coffee")
        assertThat(inCash.amount).isEqualTo(BigDecimal("3.50"))
    }

    @Test
    fun `what the app booked for a recurring transaction is left out`() {
        fun rule(description: String, amount: String, category: String) = RecurringTransaction(
            id = description, amount = BigDecimal(amount), type = EXPENSE, description = description, categoryId = category,
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 0
        )
        val rules = listOf(rule("Rent", "950", "expense_rent"), rule("", "9.99", "expense_subscriptions"))
        val entries = listOf(
            // The rent was lower once
            entry("Rent", 400, category = "expense_rent", amount = "900"), entry("rent ", 10, category = "expense_rent", amount = "950.00"),
            entry("", 3, category = "expense_subscriptions", amount = "9.99"),
            // By hand: another category, another amount
            entry("Rent", 2, category = "expense_travel"), entry("", 2, category = "expense_subscriptions", amount = "4.99")
        )

        assertThat(entries.withoutBookedBy(rules).map { it.categoryId to it.amount.toPlainString() })
            .containsExactly("expense_travel" to "5.00", "expense_subscriptions" to "4.99")
        assertThat(entries.withoutBookedBy(emptyList())).isEqualTo(entries)
    }

    @Test
    fun `a split entry is a use of each of its categories, and no suggestion without a name`() {
        val split = entry("", 1, category = "own").copy(categoryIds = setOf("own", "expense_pets"))
        val habits = habits(split, split.copy(timestamp = split.timestamp - day))
        assertThat(habits.categoryUse.keys).containsExactly("own", "expense_pets")
        assertThat(habits.categoryUse["own"]).isEqualTo(habits.categoryUse["expense_pets"])
        assertThat(habits.suggestions(EXPENSE)).isEmpty()
        assertThat(habits(split.copy(description = "Market")).suggestions(EXPENSE)).hasSize(1)
    }
}
