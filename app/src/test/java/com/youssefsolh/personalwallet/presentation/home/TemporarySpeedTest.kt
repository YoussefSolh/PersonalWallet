package com.youssefsolh.personalwallet.presentation.home

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.repository.CurrencyRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TransactionRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.WalletRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetMonthSpendingUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.math.BigDecimal

/** Not to be committed: how long the queries and sums take with 20,000 entries. */
@RunWith(RobolectricTestRunner::class)
class TemporarySpeedTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), WalletDatabase::class.java
    ).allowMainThreadQueries().build()
    private val auth: AuthRepository = mockk()
    private val users = CurrentUserProvider(auth)
    private val runner = RoomTransactionRunner(database, users)
    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), users)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), users)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val all = DefaultCategories.getDefaultCategories()
    private val categories: CategoryRepository = mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(all) }

    @Test
    fun measure() = runBlocking {
        every { auth.getCurrentUser() } returns MutableStateFlow(User(id = "alex", email = "", displayName = null))
        coEvery { auth.getDeviceGuestId() } returns "guest_1"
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        currencies.insertCurrency(Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.9")))
        listOf("a" to "USD", "b" to "USD", "c" to "EUR").forEach { (id, code) ->
            wallets.insertWallet(Wallet(id = id, name = id, balance = BigDecimal("10.00"), currency = code))
        }
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        val expense = all.filter { it.type == TransactionType.EXPENSE }
        runner.runInTransaction {
            repeat(20_000) { n ->
                database.transactionDao().insertTransaction(
                    Transaction(
                        id = "t$n", amount = BigDecimal(100 + n % 9000).movePointLeft(2), type = TransactionType.EXPENSE,
                        description = if (n % 3 == 0) "" else "Shop number $n", categoryId = expense[n % expense.size].id,
                        fromWalletId = listOf("a", "b", "c")[n % 3], toWalletId = null, timestamp = now - n * day / 14,
                        originalCurrency = if (n % 3 == 2) "EUR" else "USD"
                    ).toEntity("alex")
                )
            }
        }
        val amounts = ReportAmounts(transactions, wallets, currencies)
        val periods = GetPeriodsUseCase(FakePeriodSettings())
        val list = ListTransactionsUseCase(transactions, categories, wallets, currencies, photosOf())
        val sums = SumTransactionsUseCase(transactions, wallets, currencies)
        val report = GetReportUseCase(amounts, categories)
        val results = StringBuilder()
        suspend fun time(name: String, block: suspend () -> Any?) {
            val each = (1..5).map { val start = System.nanoTime(); block(); (System.nanoTime() - start) / 1_000_000 }
            results.append("$name: $each ms\n")
        }
        val year = periods().containing(now, com.youssefsolh.personalwallet.domain.model.ReportGranularity.YEAR)
        time("first page of all") { list(TransactionFilter(), 200).first() }
        time("five latest") { list(TransactionFilter(), 5).first() }
        time("search text, page") { list(TransactionFilter(text = "number 19"), 200).first() }
        time("search text, sums") { sums(TransactionFilter(text = "number 19")).first() }
        time("search text with accents, page") { list(TransactionFilter(text = "épicerie"), 200).first() }
        time("sums of everything") { sums(TransactionFilter()).first() }
        time("one wallet, page") { list(TransactionFilter(walletId = "a"), 200).first() }
        time("one category, page and sums") {
            val filter = TransactionFilter(categoryIds = setOf("expense_food", "expense_groceries"))
            list(filter, 200).first(); sums(filter).first()
        }
        time("whole list") { list(TransactionFilter(), null).first() }
        time("report of the year") { report(year.start, year.end).getOrThrow() }
        time("report of everything") { report(now - 20_000 * day / 14, now).getOrThrow() }
        time("month spending") { GetMonthSpendingUseCase(periods, amounts, GetReportComparisonUseCase(amounts, periods))(now).getOrThrow() }
        time("balance check") { CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow() }
        File("build/outputs/roborazzi").mkdirs()
        File("build/outputs/roborazzi/speed_actual.png").writeText(results.toString())
        println(results)
        database.close()
    }
}
