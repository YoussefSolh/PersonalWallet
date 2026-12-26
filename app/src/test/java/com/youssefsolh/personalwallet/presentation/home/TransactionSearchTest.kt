package com.youssefsolh.personalwallet.presentation.home

import android.annotation.SuppressLint
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

/** The search behind every list. On Robolectric for its Bundle, which keeps the filters while the app is closed. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TransactionSearchTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val transactions: TransactionRepository = spyk(store.transactionRepository)
    private val food = Category(id = "food", name = "Food", icon = "", color = "", type = TransactionType.EXPENSE)
    private val cafes = food.copy(id = "cafes", name = "Cafés", parentId = "food")
    private val categories: CategoryRepository = mockk {
        coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(listOf(food, cafes))
    }
    private val periods = GetPeriodsUseCase(FakePeriodSettings())
    private val names: CategoryNames = mockk {
        every { inUse() } returns { it.name }
        every { ofFees() } returns "Transfer fee"
    }

    private val previousZone = TimeZone.getDefault()
    private var now = at(Calendar.MARCH, 15)

    private fun search() = TransactionSearch(
        ListTransactionsUseCase(transactions, categories, store.walletRepository, store.currencyRepository, photosOf(), store.personDebtRepository),
        SumTransactionsUseCase(transactions, store.walletRepository, store.currencyRepository),
        categories, store.walletRepository, store.tagRepository, store.debitCards, periods, names, dispatcher
    ).apply { now = { this@TransactionSearchTest.now } }

    private val search = search()
    private val state get() = search.state.value
    private val found get() = state.rows.map { it.id }.toList()

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("cash", "0")
        store.addWallet("bank", "0")
        put("coffee", "3", "", "cafes", at(Calendar.MARCH, 14))
        put("bread", "2", "Bakery", "food", at(Calendar.MARCH, 2))
        put("dinner", "40", "Birthday", "cafes", at(Calendar.FEBRUARY, 20), wallet = "bank")
    }

    @After
    fun restoreTimeZone() = TimeZone.setDefault(previousZone)

    private fun at(month: Int, day: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(2026, month, day, 12, 0)
    }.timeInMillis

    private fun put(id: String, amount: String, description: String, category: String, time: Long, wallet: String = "cash") {
        store.transactions[id] = Transaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = description,
            categoryId = category, fromWalletId = wallet, toWalletId = null, timestamp = time
        )
    }

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.start(
        handle: SavedStateHandle = SavedStateHandle(),
        wallet: String? = null,
        initial: ListFilters = ListFilters()
    ) = search.start(backgroundScope, handle, wallet, initial)

    /** Long enough for the pause after typing. The scope the search runs in is not one that advanceUntilIdle waits for. */
    private fun TestScope.settle() {
        advanceTimeBy(1_000)
        runCurrent()
    }

    @Test
    fun `at first there is everything, without a wait and without sums`() = test {
        start()
        runCurrent()

        assertThat(found).containsExactly("coffee", "bread", "dinner").inOrder()
        assertThat(state.isLoading).isFalse()
        assertThat(state.isNarrowed).isFalse()
        assertThat(state.sums).isNull()
    }

    @Test
    fun `typing waits for a pause, clearing does not`() = test {
        start()
        settle()

        search.onTextChanged("bak")
        search.onTextChanged(" bakery ")
        assertThat(state.text).isEqualTo(" bakery ")
        advanceTimeBy(299)
        assertThat(found).hasSize(3)
        settle()

        assertThat(found).containsExactly("bread")
        coVerify(exactly = 0) { transactions.search(match { it.text == "bak" }, any()) }
        coVerify { transactions.search(match { it.text == "bakery" }, any()) }

        search.onTextChanged("")
        runCurrent()
        assertThat(found).hasSize(3)
    }

    @Test
    fun `the search also finds what the list shows when nothing was written`() = test {
        start()
        search.onTextChanged("CAFÉ")
        settle()

        assertThat(found).containsExactly("coffee", "dinner").inOrder()
    }

    @Test
    fun `all fees of transfers can be found, and what they come to`() = test {
        put("fee", "1.50", "", "other", at(Calendar.MARCH, 3))
        store.transactions["fee"] = store.transactions.getValue("fee").copy(relatedTransactionId = "moved")
        start()
        search.onTextChanged("fee")
        settle()

        assertThat(found).containsExactly("fee")
        assertThat(state.sums?.moneyOut).isEqualTo(BigDecimal("1.50"))
    }

    @Test
    fun `filters go together, and what they find is added up`() = test {
        start()
        search.onFiltersChanged(ListFilters(categoryId = "food", period = TransactionPeriod.THIS_MONTH))
        settle()

        assertThat(found).containsExactly("coffee", "bread").inOrder()
        assertThat(state.sums?.count).isEqualTo(2)
        assertThat(state.sums?.moneyOut?.toInt()).isEqualTo(5)

        search.onFiltersChanged(state.filters.copy(walletId = "bank", period = TransactionPeriod.ALL))
        settle()
        assertThat(found).containsExactly("dinner")

        search.clear()
        settle()
        assertThat(found).hasSize(3)
        assertThat(state.sums).isNull()
    }

    @Test
    fun `the categories offered leave out the app's own, deleted ones, and those of another type`() {
        val state = TransactionSearchState(
            categories = SystemCategories.all() + food + cafes.copy(isDeleted = true) +
                Category(id = "salary", name = "Salary", icon = "", color = "", type = TransactionType.INCOME)
        )
        assertThat(state.categoriesToChoose.map { it.id }).containsExactly("food", "salary")
        assertThat(state.copy(filters = ListFilters(type = TransactionType.EXPENSE)).categoriesToChoose).containsExactly(food)
        // Transfers have none that the user could choose
        assertThat(state.copy(filters = ListFilters(type = TransactionType.TRANSFER)).categoriesToChoose).isEmpty()
    }

    @Test
    fun `the list of one wallet stays with that wallet`() = test {
        start(wallet = "cash")
        settle()
        assertThat(found).containsExactly("coffee", "bread").inOrder()
        assertThat(state.isNarrowed).isFalse()

        search.clear()
        settle()
        assertThat(found).hasSize(2)
    }

    @Test
    fun `a list behind a number begins with its filters, and is free once the user changes them`() = test {
        put("correction", "7", "", SystemCategories.ADJUSTMENT_EXPENSE, at(Calendar.MARCH, 3))
        start(initial = ListFilters(type = TransactionType.EXPENSE, onlyInReports = true))
        settle()
        assertThat(found).doesNotContain("correction")

        search.onFiltersChanged(state.filters.copy(period = TransactionPeriod.THIS_MONTH))
        settle()
        assertThat(found).containsExactly("coffee", "correction", "bread").inOrder()
    }

    @Test
    fun `this month is another one when the next has begun`() = test {
        start(initial = ListFilters(period = TransactionPeriod.THIS_MONTH))
        settle()
        assertThat(found).hasSize(2)

        now = at(Calendar.APRIL, 1)
        search.onShown()
        settle()

        assertThat(found).isEmpty()
        assertThat(state.today).isEqualTo(now)
    }

    @Test
    fun `a long history is read in steps, and as a whole when it is asked for`() = test {
        store.transactions.clear()
        (1..450).forEach { put("t$it", "1", "", "food", at(Calendar.MARCH, 14) - it) }
        start()
        settle()
        assertThat(found).hasSize(200)
        assertThat(state.hasMore).isTrue()

        // Reaching the end of the list is reported more than once
        search.loadMore()
        search.loadMore()
        settle()
        assertThat(found).hasSize(400)

        search.loadMore()
        settle()
        assertThat(found).hasSize(450)
        assertThat(state.hasMore).isFalse()

        // Something else is looked for from the start again
        search.onFiltersChanged(ListFilters(type = TransactionType.EXPENSE))
        settle()
        assertThat(found).hasSize(200)
        assertThat(state.sums?.count).isEqualTo(450)
        assertThat(search.everything().rows).hasSize(450)
    }

    @Test
    fun `a failed load can be tried again`() = test {
        coEvery { transactions.search(any(), any()) } throws IllegalStateException("disk")
        start()
        settle()
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.transactions_load_failed))
        assertThat(state.isLoading).isFalse()

        coEvery { transactions.search(any(), any()) } answers { callOriginal() }
        search.retry()
        settle()
        assertThat(state.error).isNull()
        assertThat(found).hasSize(3)
    }

    @SuppressLint("RestrictedApi")
    @Test
    fun `search and filters are still there after Android closed the app`() = test {
        val before = SavedStateHandle()
        start(before)
        search.onFiltersChanged(ListFilters(categoryId = "cafes"))
        search.onTextChanged("birth")
        settle()

        val after = search()
        after.start(
            backgroundScope,
            SavedStateHandle.createHandle(before.savedStateProvider().saveState(), null),
            // What the screen asks for when it opens does not take the place of what the user chose
            initial = ListFilters(type = TransactionType.INCOME)
        )
        settle()

        assertThat(after.state.value.text).isEqualTo("birth")
        assertThat(after.state.value.filters).isEqualTo(ListFilters(categoryId = "cafes"))
        assertThat(after.state.value.rows.map { it.id }.toList()).containsExactly("dinner")
    }

    // Debit cards

    private val visa = DebitCard("visa", walletId = "bank", name = "Visa")

    @Test
    fun `what was paid with a card is found, and added up`() = test {
        store.debitCards.insert(visa)
        store.transactions["dinner"] = store.transactions.getValue("dinner").copy(debitCardId = "visa")
        start()
        settle()
        search.onFiltersChanged(state.filters.copy(debitCardId = "visa"))
        settle()
        assertThat(found).containsExactly("dinner")
        assertThat(state.sums?.count).isEqualTo(1)
        assertThat(state.debitCardsToChoose).containsExactly(visa)
    }

    @Test
    fun `the list of a wallet offers its own cards only`() = test {
        store.debitCards.insert(visa)
        start(wallet = "cash")
        settle()
        assertThat(state.debitCardsToChoose).isEmpty()
    }

    @Test
    fun `cards that are not used any more are offered, deleted ones are not, and the chosen one always is`() {
        val old = visa.copy(id = "old", isActive = false)
        val deleted = visa.copy(id = "deleted", isDeleted = true)
        val ofGone = visa.copy(id = "of gone", walletId = "gone")
        val other = visa.copy(id = "other", walletId = "cash")
        val state = TransactionSearchState(
            wallets = listOf(store.wallets.getValue("bank"), store.wallets.getValue("cash")), debitCards = listOf(visa, old, deleted, ofGone, other)
        )
        fun offered(filters: ListFilters) = state.copy(filters = filters).debitCardsToChoose.map { it.id }
        assertThat(offered(ListFilters())).containsExactly("visa", "old", "other").inOrder()
        assertThat(offered(ListFilters(walletId = "bank"))).containsExactly("visa", "old").inOrder()
        assertThat(offered(ListFilters(debitCardId = "deleted"))).containsExactly("visa", "old", "deleted", "other").inOrder()
    }
}
