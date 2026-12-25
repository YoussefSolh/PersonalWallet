package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.matches
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** The query of a filter on a real database, compared with the same rule in Kotlin. */
@RunWith(RobolectricTestRunner::class)
class TransactionQueryTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)

    @After
    fun close() = database.close()

    private val tags = mapOf(
        "lunch" to listOf("Work", "Crème 2027"), "saved" to listOf("work"), "shop" to listOf("Work 2"), "odd" to listOf("Work"), "pay" to listOf("[x]")
    )

    private val all = listOf(
        transaction("lunch", 10, TransactionType.EXPENSE, "Lunch with Sam", "cafes", from = "cash"),
        transaction("shop", 20, TransactionType.EXPENSE, "", "food", from = "bank"),
        transaction("pay", 30, TransactionType.INCOME, "Pay", "salary", to = "bank"),
        transaction("saved", 40, TransactionType.TRANSFER, "", SystemCategories.TRANSFER, from = "bank", to = "cash"),
        transaction("fee", 45, TransactionType.EXPENSE, "", "other", from = "bank").copy(relatedTransactionId = "saved"),
        transaction("lent", 50, TransactionType.EXPENSE, "sam", SystemCategories.DEBT_LENT, from = "cash"),
        transaction("corrected", 60, TransactionType.INCOME, "", SystemCategories.ADJUSTMENT_INCOME, to = "cash"),
        transaction("coffee", 70, TransactionType.EXPENSE, "Кофе 100%_", "cafes", from = "cash"),
        transaction("odd", 80, TransactionType.EXPENSE, "a[l^]?*-🍕]", "odd", from = "bank"),
        transaction("bistro", 2, TransactionType.EXPENSE, "Crème brûlée, ŁÓDŹ", "odd", from = "bank"),
        transaction("arabic", 3, TransactionType.EXPENSE, "أكل وقهوة في المستشفى", "odd", from = "bank"),
        split("market", 90, "Market", "food" to "", "home" to "Bread and Кофе \"extra\"", "home" to "50% [off]"),
        // What the parts are stored as has words of its own, and somebody can write them, or the id of a category
        split("strange", 95, "", "odd" to "", "gifts" to "\"categoryId\":\"salary\"", "gifts" to "cafes"),
        split("both", 97, "", "home" to "", "cafes" to "sam").copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "bank")
    ).map { it.copy(isChecked = it.id in setOf("lunch", "saved", "odd"), updatedAt = it.timestamp + 1_000, tags = tags[it.id].orEmpty()) }

    private fun transaction(
        id: String, time: Long, type: TransactionType, description: String, category: String, from: String? = null, to: String? = null
    ) = Transaction(
        id = id, amount = BigDecimal("1.50"), type = type, description = description, categoryId = category,
        fromWalletId = from, toWalletId = to, timestamp = time, createdAt = time, originalCurrency = "EUR",
        destinationAmount = if (type == TransactionType.TRANSFER) BigDecimal("1.40") else null
    )

    private fun split(id: String, time: Long, description: String, vararg parts: Pair<String, String>) =
        transaction(id, time, TransactionType.EXPENSE, description, parts.first().first, from = "cash").copy(
            amount = BigDecimal(parts.size),
            parts = parts.map { (category, note) -> TransactionPart(category, BigDecimal.ONE, note) }
        )

    private fun insertAll() = runBlocking {
        all.forEach { transactions.insertTransaction(it) }
        transactions.insertTransaction(all.first().copy(id = "deleted", isDeleted = true))
    }

    @Test
    fun `the database finds what the filter says`() = runBlocking {
        insertAll()
        val filters = listOf(
            TransactionFilter(),
            TransactionFilter(type = TransactionType.EXPENSE),
            TransactionFilter(walletId = "cash"),
            TransactionFilter(walletId = "nowhere"),
            TransactionFilter(categoryIds = setOf("food", "cafes")),
            TransactionFilter(categoryIds = setOf("home")),
            TransactionFilter(categoryIds = setOf("home", "cafes"), walletId = "bank"),
            TransactionFilter(categoryIds = setOf("salary")),
            TransactionFilter(categoryIds = setOf("gifts", "odd"), type = TransactionType.EXPENSE, walletId = "cash"),
            TransactionFilter(text = "bread"),
            TransactionFilter(text = "\"EXTRA\""),
            TransactionFilter(text = "% [OFF"),
            TransactionFilter(text = "amount"),
            TransactionFilter(text = "categoryId"),
            TransactionFilter(text = "home"),
            TransactionFilter(text = "nothing like it", textCategoryIds = setOf("home", "gifts"), walletId = "cash"),
            TransactionFilter(start = 20, end = 50),
            TransactionFilter(start = 21),
            TransactionFilter(end = 19),
            TransactionFilter(onlyInReports = true),
            TransactionFilter(text = "SAM"),
            TransactionFilter(text = "sam", textCategoryIds = setOf("food", "salary")),
            TransactionFilter(text = "%_"),
            // Signs that could stand for others in a pattern
            TransactionFilter(text = "*"),
            TransactionFilter(text = "S?m"),
            TransactionFilter(text = "[l^]"),
            TransactionFilter(text = "[L^]?*-🍕"),
            TransactionFilter(text = "кОФЕ"),
            TransactionFilter(text = "é", textCategoryIds = setOf("cafes")),
            TransactionFilter(text = "creme BRULEE"),
            TransactionFilter(text = "çrème"),
            TransactionFilter(text = "اكل وقهوه في المستشفي"),
            TransactionFilter(text = "a", type = TransactionType.EXPENSE, walletId = "cash", start = 15, onlyInReports = false),
            TransactionFilter(text = "fee", textNamesFees = true),
            TransactionFilter(text = "e", textCategoryIds = setOf("cafes"), textNamesFees = true, walletId = "bank"),
            TransactionFilter(tagSpellings = setOf("Work")),
            TransactionFilter(tagSpellings = setOf("Work", "work")),
            TransactionFilter(tagSpellings = setOf("Work", "work"), walletId = "bank"),
            TransactionFilter(tagSpellings = setOf("Work", "work"), walletId = "cash", text = "sam", type = TransactionType.EXPENSE),
            TransactionFilter(tagSpellings = setOf("nobody has it")),
            TransactionFilter(text = "work"),
            TransactionFilter(text = "#creme 20"),
            TransactionFilter(text = "[X]"),
            TransactionFilter(isChecked = true),
            TransactionFilter(isChecked = false, walletId = "cash"),
            // What has been ticked since then, and all that is not
            TransactionFilter(uncheckedSince = 1_040),
            TransactionFilter(uncheckedSince = 1_041, walletId = "bank")
        )
        for (filter in filters) {
            val expected = all.filter(filter::matches).sortedByDescending { it.timestamp }.map { it.id }
            assertWithMessage("$filter").that(transactions.search(filter).first().map { it.id })
                .containsExactlyElementsIn(expected).inOrder()
            assertWithMessage("amounts of $filter").that(transactions.amounts(filter).first()).hasSize(expected.size)
        }
        assertThat(transactions.search(TransactionFilter(text = "BREAD and кофе \"")).first().map { it.id }).containsExactly("market")
        assertThat(transactions.search(TransactionFilter(categoryIds = setOf("home"))).first().map { it.id }).containsExactly("both", "market")
        // So that the list above can't agree on nothing at all
        assertThat(transactions.search(TransactionFilter(text = "SAM")).first().map { it.id }).containsExactly("both", "lent", "lunch").inOrder()
        assertThat(transactions.search(TransactionFilter(text = "кОФЕ")).first()).hasSize(2)
        assertThat(transactions.search(TransactionFilter(text = "[L^]?*-🍕")).first()).hasSize(1)
        assertThat(transactions.search(TransactionFilter(text = "*")).first()).hasSize(1)
        assertThat(transactions.search(TransactionFilter(text = "creme BRULEE")).first()).hasSize(1)
        assertThat(transactions.search(TransactionFilter(text = "اكل وقهوه في المستشفي")).first()).hasSize(1)
        assertThat(transactions.search(TransactionFilter(text = "fee", textNamesFees = true)).first().map { it.id }).containsExactly("fee")
        assertThat(transactions.search(TransactionFilter(uncheckedSince = 1_041)).first().map { it.id }).doesNotContain("saved")
        assertThat(transactions.search(TransactionFilter(uncheckedSince = 1_040)).first().map { it.id }).contains("saved")
    }

    @Test
    fun `what was deleted is only found when it is asked for`() = runBlocking {
        insertAll()
        listOf("early" to 5L, "late" to 7L).forEach { (id, deletedAt) ->
            transactions.insertTransaction(all.first().copy(id = id, isDeleted = true, updatedAt = deletedAt))
        }
        assertThat(transactions.search(TransactionFilter()).first()).hasSize(all.size)
        // Among them the one that all these tests have, deleted at 1_010
        assertThat(transactions.search(TransactionFilter(deletedSince = 7)).first().map { it.id }).containsExactly("late", "deleted")
        assertThat(transactions.search(TransactionFilter(deletedSince = 8)).first().map { it.id }).containsExactly("deleted")

        transactions.removeDeleted(listOf("late", "lunch"))
        assertThat(transactions.search(TransactionFilter(deletedSince = 0)).first().map { it.id }).containsExactly("early", "deleted")
        assertThat(transactions.search(TransactionFilter()).first().map { it.id }).contains("lunch")
    }

    @Test
    fun `a text of any length can be looked for`() = runBlocking {
        val long = "ãÉìôu ".repeat(1_000)
        transactions.insertTransaction(transaction("long", 10, TransactionType.EXPENSE, long, "odd", from = "bank"))
        assertThat(transactions.search(TransactionFilter(text = "aeiou ".repeat(1_000))).first()).hasSize(1)
        assertThat(transactions.search(TransactionFilter(text = "aeiou ".repeat(2) + "x")).first()).isEmpty()
    }

    @Test
    fun `a limit counts what was found, the newest first`() = runBlocking {
        insertAll()
        val expenses = TransactionFilter(type = TransactionType.EXPENSE)
        assertThat(transactions.search(expenses, limit = 2).first().map { it.id }).containsExactly("strange", "market").inOrder()
        assertThat(transactions.search(TransactionFilter(text = "é", textCategoryIds = setOf("cafes")), limit = 1).first().map { it.id })
            .containsExactly("both")
        Unit
    }

    @Test
    fun `transactions of the same moment keep one order, the one entered last first`() = runBlocking {
        listOf("a" to 1L, "c" to 3L, "b" to 2L).forEach { (id, created) ->
            transactions.insertTransaction(all.first().copy(id = id, timestamp = 5, createdAt = created))
        }
        assertThat(transactions.search(TransactionFilter()).first().map { it.id }).containsExactly("c", "b", "a").inOrder()
    }

    @Test
    fun `an amount comes with all that a sum needs`() = runBlocking {
        insertAll()
        val moved = transactions.amounts(TransactionFilter(type = TransactionType.TRANSFER)).first().single()
        assertThat(moved.amount).isEqualTo(BigDecimal("1.50"))
        assertThat(moved.destinationAmount).isEqualTo(BigDecimal("1.40"))
        assertThat(moved.currency).isEqualTo("EUR")
        assertThat(moved.fromWalletId to moved.toWalletId).isEqualTo("bank" to "cash")
    }
}
