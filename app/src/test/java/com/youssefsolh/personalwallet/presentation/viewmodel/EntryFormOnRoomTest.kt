package com.youssefsolh.personalwallet.presentation.viewmodel

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.exporting.ExportRepositoryImpl
import com.youssefsolh.personalwallet.data.exporting.Spreadsheet
import com.youssefsolh.personalwallet.data.exporting.TablesExporter
import com.youssefsolh.personalwallet.data.repository.BelongingRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.BudgetRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CircleRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.TagRepositoryImpl
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportEverythingUseCase
import com.youssefsolh.personalwallet.domain.exporting.PlainWords
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.Report
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.pdf.PdfReportTarget
import com.youssefsolh.personalwallet.domain.pdf.PdfSummary
import com.youssefsolh.personalwallet.domain.pdf.PdfTransaction
import com.youssefsolh.personalwallet.domain.pdf.WritePdfReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportComparisonUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetReportUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.SettleDebtUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.cards.offersInstalments
import com.youssefsolh.personalwallet.presentation.entry.PreparedEntry
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.arrivesAtBothRates
import com.youssefsolh.personalwallet.presentation.entry.available
import com.youssefsolh.personalwallet.presentation.entry.canBeDebt
import com.youssefsolh.personalwallet.presentation.entry.canBeSplit
import com.youssefsolh.personalwallet.presentation.entry.hasRate
import com.youssefsolh.personalwallet.presentation.entry.isBetweenCurrencies
import com.youssefsolh.personalwallet.presentation.entry.isKeptWholeByInstalments
import com.youssefsolh.personalwallet.presentation.entry.isSplit
import com.youssefsolh.personalwallet.presentation.entry.offersSplit
import com.youssefsolh.personalwallet.presentation.entry.overdraws
import com.youssefsolh.personalwallet.presentation.entry.received
import com.youssefsolh.personalwallet.presentation.entry.SharingWay
import com.youssefsolh.personalwallet.presentation.entry.myPartText
import com.youssefsolh.personalwallet.presentation.entry.unit
import com.youssefsolh.personalwallet.presentation.exporting.TranslatedExportWords
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.finish
import com.youssefsolh.personalwallet.testutil.photosOf
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The form with the real rules and a real database behind it: all that belongs to a transfer, and an
 * amount that the bank has and the wallet has not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EntryFormOnRoomTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val room = RoomWallet()
    private val savedEntries = SavedEntries()
    private val opened = mutableListOf<AddTransactionViewModel>()

    /** One thread, as in the app. On several, the form could be filled in at the moment in which a test types. */
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    /** Cash starts with 100.00 and the bank with 1000.00. */
    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(main)
        room.setUp()
    }

    @After
    fun tearDown() {
        opened.forEach { it.finish() }
        Dispatchers.resetMain()
        main.close()
        room.close()
    }

    /** [open] says what the form is for. Not called "start", which would be the function of the view model below. */
    private fun form(saved: SavedStateHandle = SavedStateHandle(), open: AddTransactionViewModel.() -> Unit) = AddTransactionViewModel(
        room.add,
        GetCategoriesUseCase(room.categories),
        GetAllWalletsUseCase(room.wallets),
        GetTransactionByIdUseCase(room.transactions),
        room.update,
        GetCategoryByIdUseCase(room.categories),
        mockk { coEvery { this@mockk(any()) } returns EntryHabits.NONE },
        mockk { coEvery { this@mockk(any(), any(), any()) } returns emptyList() },
        room.currencies,
        savedEntries,
        room.instalments,
        room.debitCards,
        room.shared,
        saved
    ).apply {
        opened += this
        open()
        waitFor { !it.isLoading && it.areWalletsLoaded && it.currencies.isNotEmpty() }
        // What has just shown that the form is ready may still be at work
        runBlocking(main) { }
    }

    private fun AddTransactionViewModel.waitFor(condition: (AddTransactionUiState) -> Boolean): AddTransactionUiState =
        runBlocking { withTimeout(10_000) { uiState.first(condition) } }

    private fun AddTransactionViewModel.saveIt() {
        save()
        waitFor { it.isSaved }
    }

    private val AddTransactionViewModel.wallets: Map<String, Wallet> get() = uiState.value.allWallets.associateBy { it.id }

    private suspend fun all() = room.transactions.getAllTransactions().first()

    private suspend fun fee() = all().singleOrNull { it.isTransferFee }

    private suspend fun addGoal(balance: String) = room.wallets.insertWallet(
        Wallet(
            id = "goal", name = "Trip", balance = BigDecimal(balance), openingBalance = BigDecimal(balance), currency = "USD",
            kind = WalletKind.SAVINGS
        )
    )

    private fun AddTransactionViewModel.category(id: String): Category =
        waitFor { state -> state.categories.any { it.id == id } }.categories.first { it.id == id }

    private suspend fun undoLast() = room.undoSaved(savedEntries.notice.value!!.entry!!).getOrThrow()

    // Debit cards, and what the app has prepared

    private suspend fun addVisa() = DebitCard("visa", "bank", "Visa").also { room.debitCards.insert(it) }

    @Test
    fun `what was paid with a card is booked in its account, and the next one begins with it`() = runBlocking<Unit> {
        val visa = addVisa()
        form { start(walletId = "cash") }.apply {
            waitFor { it.debitCards.isNotEmpty() }
            onPaidWith(wallets.getValue("bank"), visa)
            onAmountChanged("12.50")
            saveIt()
        }
        val lunch = all().single()
        assertThat(lunch.fromWalletId to lunch.debitCardId).isEqualTo("bank" to "visa")
        room.assertBalances("bank" to "987.50", "cash" to "100.00")

        // Another wallet has no such card
        form { start(transactionId = lunch.id) }.apply {
            waitFor { it.debitCard == visa }
            onWalletSelected(wallets.getValue("cash"))
            assertThat(uiState.value.debitCard).isNull()
            saveIt()
        }
        assertThat(all().single().debitCardId).isNull()
        room.assertBalances("bank" to "1000.00", "cash" to "87.50")
    }

    @Test
    fun `a card that was deleted stays on what was paid with it, and is on nothing new`() = runBlocking<Unit> {
        val visa = addVisa()
        form { start(walletId = "bank") }.apply {
            waitFor { it.debitCards.isNotEmpty() }
            onPaidWith(wallets.getValue("bank"), visa)
            onAmountChanged("5")
            saveIt()
        }
        room.debitCards.update(visa.copy(isDeleted = true))
        val stored = all().single()
        form { start(transactionId = stored.id) }.apply {
            waitFor { it.debitCard?.id == "visa" }
            onAmountChanged("6")
            saveIt()
        }
        assertThat(all().single().debitCardId).isEqualTo("visa")
        form { start(repeatId = stored.id) }.apply {
            waitFor { !it.isLoading && it.allDebitCards.isNotEmpty() }
            saveIt()
        }
        assertThat(all().map { it.debitCardId }).containsExactly("visa", null)
        room.assertBalances("bank" to "988.00", "cash" to "100.00")
    }

    @Test
    fun `who saves before the cards have been read loses none`() {
        val lunch = Transaction(
            id = "t", amount = BigDecimal("5"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food", fromWalletId = "bank",
            toWalletId = null, debitCardId = "visa"
        )
        val state = AddTransactionUiState(isEditMode = true, stored = lunch, sourceWalletId = "bank", debitCardId = "visa")
        assertThat(state.debitCard).isNull()
        assertThat(state.debitCardToSave).isEqualTo("visa")
        assertThat(state.copy(sourceWalletId = "cash").debitCardToSave).isNull()
        assertThat(state.copy(stored = null, isEditMode = false).debitCardToSave).isNull()
    }

    @Test
    fun `cash taken out with a card, and interest that is due, come filled in`() = runBlocking<Unit> {
        addVisa()
        form { start("bank", TransactionType.TRANSFER, prepared = PreparedEntry(toWalletId = "cash", debitCardId = "visa")) }.apply {
            waitFor { it.debitCard != null }
            onAmountChanged("40")
            onFeeChanged("1")
            saveIt()
        }
        room.assertBalances("bank" to "959.00", "cash" to "140.00")
        assertThat(all().map { it.debitCardId }.distinct()).containsExactly("visa")

        val day = LocalDays.number(System.currentTimeMillis()) - 3
        form { start("bank", TransactionType.INCOME, prepared = PreparedEntry("4.20", "income_interest", day)) }.apply {
            waitFor { it.selectedCategory != null }
            assertThat(uiState.value.amount).isEqualTo("4.20")
            saveIt()
        }
        val interest = all().single { it.type == TransactionType.INCOME }
        assertThat(interest.categoryId).isEqualTo("income_interest")
        assertThat(LocalDays.number(interest.timestamp)).isEqualTo(day)
        room.assertBalances("bank" to "963.20", "cash" to "140.00")
    }

    @Test
    fun `the form for interest settles it, whatever has become of it`() = runBlocking<Unit> {
        val day = LocalDays.number(System.currentTimeMillis()) - 3
        form { start("bank", TransactionType.INCOME, prepared = PreparedEntry("4.20", "income_interest", day, isInterest = true)) }.apply {
            onCategorySelected(category("income_other"))
            onWalletSelected(wallets.getValue("cash"))
            saveIt()
        }
        assertThat(room.wallets.getWalletById("bank")!!.interestSettledUntil).isEqualTo(day)
        undoLast()
        assertThat(room.wallets.getWalletById("bank")!!.interestSettledUntil).isNull()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")
        // Any other income says nothing about interest
        form { start("bank", TransactionType.INCOME) }.apply {
            onAmountChanged("5")
            saveIt()
        }
        assertThat(room.wallets.getWalletById("bank")!!.interestSettledUntil).isNull()
    }

    // Tags

    @Test
    fun `tags are saved, kept while Android closes the app, and come along when it is repeated`() = runBlocking<Unit> {
        val saved = SavedStateHandle()
        form(saved) { start(walletId = "cash") }.apply {
            onAmountChanged("5")
            onTagsChanged(listOf("Holiday 2027", "Rome"))
        }
        form(saved.afterProcessDeath()) { start(walletId = "cash") }.apply {
            assertThat(uiState.value.tags).containsExactly("Holiday 2027", "Rome").inOrder()
            saveIt()
        }
        val first = all().single()
        assertThat(first.tags).containsExactly("Holiday 2027", "Rome").inOrder()

        form { start(repeatId = first.id) }.apply {
            assertThat(uiState.value.tags).containsExactly("Holiday 2027", "Rome").inOrder()
            onTagsChanged(listOf("Rome"))
            saveIt()
        }
        assertThat(all().map { it.tags }).containsExactly(listOf("Holiday 2027", "Rome"), listOf("Rome"))
        undoLast()
        assertThat(all().single().tags).hasSize(2)
    }

    @Test
    fun `the tags of an edited transaction can be taken away, and that can be undone`() = runBlocking<Unit> {
        room.add(RoomWallet.transfer("t", "10.00").copy(tags = listOf("Trip"))).getOrThrow()
        form { start(transactionId = "t") }.apply {
            assertThat(hasChanges.first()).isFalse()
            onTagsChanged(emptyList())
            assertThat(hasChanges.first()).isTrue()
            saveIt()
        }
        assertThat(room.stored("t").tags).isEmpty()
        undoLast()
        assertThat(room.stored("t").tags).containsExactly("Trip")
    }

    // What the bank has

    @Test
    fun `an amount that was found at the bank is on the form, and what is saved is ticked`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.EXPENSE, foundAmount = "12.50") }.apply {
            assertThat(uiState.value.amount).isEqualTo("12.50")
            assertThat(uiState.value.type).isEqualTo(TransactionType.EXPENSE)
            saveIt()
        }
        assertThat(all().single().isChecked).isTrue()
        room.assertBalances("bank" to "987.50", "cash" to "100.00")
    }

    @Test
    fun `in another wallet it was not found there`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.EXPENSE, foundAmount = "12.50") }.apply {
            onWalletSelected(wallets.getValue("cash"))
            saveIt()
        }
        assertThat(all().single().isChecked).isFalse()
        form { start(walletId = "bank") }.apply {
            onAmountChanged("1")
            saveIt()
        }
        assertThat(all().none { it.isChecked }).isTrue()
    }

    @Test
    fun `it is still known after Android has closed the app`() = runBlocking {
        val saved = SavedStateHandle()
        val open: AddTransactionViewModel.() -> Unit = { start(walletId = "bank", type = TransactionType.INCOME, foundAmount = "8.00") }
        form(saved, open).onDescriptionChanged("Interest")
        form(saved.afterProcessDeath(), open).apply {
            assertThat(uiState.value.description).isEqualTo("Interest")
            saveIt()
        }
        val interest = all().single()
        assertThat(interest.isChecked).isTrue()
        assertThat(interest.amount).isEqualTo(BigDecimal("8.00"))
    }

    // Instalments

    private suspend fun addCard() = room.wallets.insertWallet(
        Wallet(id = "card", name = "Visa", balance = BigDecimal.ZERO, currency = "USD", kind = WalletKind.CARD, creditLimit = BigDecimal("1000"))
    )

    @Test
    fun `a purchase in instalments is written down with its first part, and undone as a whole`() = runBlocking {
        addCard()
        form { start(walletId = "card", type = TransactionType.EXPENSE) }.apply {
            onAmountChanged("100")
            onDescriptionChanged("TV")
            assertThat(uiState.value.offersInstalments).isTrue()
            onInstalmentsChanged("")
            save()
            assertThat(uiState.value.instalmentsError).isNotNull()
            onInstalmentsChanged("3")
            saveIt()
        }
        assertThat(all().single().amount).isEqualTo(BigDecimal("33.33"))
        with(room.recurring.getAll().first().single()) {
            assertThat(instalmentTotal).isEqualTo(BigDecimal("100.00"))
            assertThat(description).isEqualTo("TV")
            assertThat(times).isEqualTo(3)
            assertThat(nextIndex).isEqualTo(1)
        }
        room.assertBalances("card" to "-33.33")

        assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()
        assertThat(all()).isEmpty()
        assertThat(room.recurring.getAll().first()).isEmpty()
        room.assertBalances("card" to "0.00")
    }

    @Test
    fun `a purchase is split or paid in instalments, not both`() = runBlocking {
        addCard()
        form { start(walletId = "card", type = TransactionType.EXPENSE) }.apply {
            assertThat(uiState.value.canBeSplit).isTrue()
            assertThat(uiState.value.offersSplit).isFalse()
            onCategorySelected(category("expense_groceries"))
            assertThat(uiState.value.offersSplit).isTrue()
            onInstalmentsChanged("3")
            assertThat(uiState.value.canBeSplit).isFalse()
            assertThat(uiState.value.isKeptWholeByInstalments).isTrue()
            split.onSplit()
            assertThat(uiState.value.isSplit).isFalse()
            onInstalmentsChanged(null)
            split.onSplit()
            assertThat(uiState.value.isSplit).isTrue()
            assertThat(uiState.value.offersInstalments).isFalse()
        }
        Unit
    }

    private class Paper : PdfReportTarget {
        lateinit var summary: PdfSummary
        val rows = mutableListOf<PdfTransaction>()

        override fun begin(summary: PdfSummary) {
            this.summary = summary
        }

        override fun add(transactions: List<PdfTransaction>) {
            rows += transactions
        }
    }

    @Test
    fun `a purchase with a card, split and with a tag, from the form to the reports, the paper, the tables and back`() = runBlocking<Unit> {
        val context: Application = ApplicationProvider.getApplicationContext()
        val folder = ExportFolder(context)
        addCard()
        form { start(walletId = "card", type = TransactionType.EXPENSE) }.apply {
            onAmountChanged("55")
            onDescriptionChanged("Market hall")
            onCategorySelected(category("expense_groceries"))
            split.onSplit()
            split.onAmountChanged(0, "40")
            split.onCategorySelected(1, category("expense_gifts"))
            split.onNoteChanged(1, "For Sam")
            onTagsChanged(listOf("Holiday 2027"))
            saveIt()
        }
        val stored = all().single()
        room.assertBalances("card" to "-55.00")
        assertThat(room.cards("card").first()!!.standing.owed).isEquivalentAccordingToCompareTo(BigDecimal("55"))

        val tags = TagRepositoryImpl(room.database.tagDao(), room.owner)
        val byTag = TransactionFilter(tagSpellings = setOf("Holiday 2027"))
        assertThat(tags.observeTags().first().map { it.name to it.uses }).containsExactly("Holiday 2027" to 1)
        assertThat(room.transactions.search(byTag).first().map { it.id }).containsExactly(stored.id)

        val exported = ExportRepositoryImpl(room.database.exportDao(), room.database.attachmentDao(), room.owner)
        val amounts = ReportAmounts(room.transactions, room.wallets, room.currencies)
        val report = GetReportUseCase(amounts, room.categories)
        val periods = GetPeriodsUseCase(FakePeriodSettings())
        val writePdf = WritePdfReportUseCase(
            report, GetReportComparisonUseCase(amounts, periods), periods, exported, room.transactions, room.categories, room.currencies, room.runner
        )
        val day = ReportBuckets.Range(LocalDays.start(LocalDays.number(stored.timestamp)), LocalDays.start(LocalDays.number(stored.timestamp) + 1) - 1)
        suspend fun paper() = Paper().also { writePdf(PdfChoice(day, withTransactions = true), PlainWords, it) }
        val exporter = TablesExporter(
            folder,
            ExportEverythingUseCase(
                exported, room.categories, room.currencies, BudgetRepositoryImpl(room.database.budgetDao(), room.owner, room.runner), room.recurring,
                PersonDebtRepositoryImpl(room.database.personDebtDao(), room.owner, room.runner), photosOf(), room.debitCards,
                CircleRepositoryImpl(room.database.savingsCircleDao(), room.owner, room.runner),
                LoanRepositoryImpl(room.database.loanDao(), room.owner, room.runner),
                BelongingRepositoryImpl(room.database.belongingDao(), room.owner, room.runner), room.runner
            )
        ) { TranslatedExportWords(context) }
        suspend fun table(): List<Map<String, String>> {
            val file = exporter.export(ExportChoice()) {}.getOrThrow().file
            val text = Spreadsheet.unpack(file.readBytes()).getValue("Transactions.csv").toString(Charsets.UTF_8)
            return Spreadsheet("Transactions", text, separator = ',', decimalSign = '.').rows
        }

        fun Report.byCategory() = categories.associate { it.categoryId to it.totalAmount.toPlainString() }
        val spent = mapOf("expense_groceries" to "40.00", "expense_gifts" to "15.00")
        assertThat(report(day.start, day.end).getOrThrow().byCategory()).isEqualTo(spent)

        with(paper()) {
            assertThat(summary.report.byCategory()).isEqualTo(spent)
            val card = summary.wallets.single { it.isCard }
            assertThat(card.closing).isEquivalentAccordingToCompareTo(BigDecimal("-55"))
            val row = rows.single()
            assertThat(row.description).isEqualTo("Market hall")
            assertThat(row.categories.map { it.amount!!.toPlainString() to it.description }).containsExactly("40.00" to "", "15.00" to "For Sam").inOrder()
            assertThat(row.changes.single().amount).isEquivalentAccordingToCompareTo(BigDecimal("-55"))
        }

        val lines = table()
        assertThat(lines.map { BigDecimal(it.getValue("Amount")).toPlainString() }).containsExactly("-40.00", "-15.00").inOrder()
        assertThat(lines.map { it["Wallet"] }.toSet()).containsExactly("Visa")
        assertThat(lines.map { it["Tags"] }.toSet()).containsExactly("Holiday 2027")

        undoLast()
        assertThat(all()).isEmpty()
        room.assertBalances("card" to "0.00")
        assertThat(room.cards("card").first()!!.standing.owed.signum()).isEqualTo(0)
        assertThat(tags.observeTags().first()).isEmpty()
        assertThat(room.transactions.search(byTag).first()).isEmpty()
        assertThat(report(day.start, day.end).getOrThrow().categories).isEmpty()
        assertThat(paper().rows).isEmpty()
        assertThat(table()).isEmpty()
        folder.deleteAll()
    }

    @Test
    fun `what was typed about instalments does not count for another wallet or type`() = runBlocking {
        addCard()
        form { start(walletId = "card", type = TransactionType.EXPENSE) }.apply {
            onAmountChanged("100")
            onInstalmentsChanged("3")
            onWalletSelected(wallets.getValue("bank"))
            assertThat(uiState.value.offersInstalments).isFalse()
            saveIt()
        }
        assertThat(all().single().amount).isEqualTo(BigDecimal("100.00"))
        assertThat(room.recurring.getAll().first()).isEmpty()
    }

    @Test
    fun `the number of months is still there after Android has closed the app`() = runBlocking {
        addCard()
        val saved = SavedStateHandle()
        val open: AddTransactionViewModel.() -> Unit = { start(walletId = "card", type = TransactionType.EXPENSE) }
        form(saved, open).apply {
            onAmountChanged("0.05")
            onInstalmentsChanged("6")
        }
        form(saved.afterProcessDeath(), open).apply {
            assertThat(uiState.value.instalments).isEqualTo("6")
            save()
            // Less than a cent a month
            assertThat(uiState.value.instalmentsError).isNotNull()
        }
        assertThat(all()).isEmpty()
    }

    @Test
    fun `paying a card is no debt, and spending more than there is on it needs no warning`() = runBlocking {
        addCard()
        form { start(walletId = "bank", type = TransactionType.TRANSFER) }.apply {
            onAmountChanged("5000")
            onDestinationSelected(wallets.getValue("card"))
            assertThat(uiState.value.canBeDebt).isFalse()
            assertThat(uiState.value.overdraws).isTrue()
            onWalletSelected(wallets.getValue("card"))
            assertThat(uiState.value.overdraws).isFalse()
        }
        Unit
    }

    // What a transfer cost

    @Test
    fun `a transfer with a fee is saved and undone as one`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.TRANSFER) }.apply {
            onAmountChanged("100")
            onFeeChanged("2.5")
            saveIt()
        }
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        room.assertBalances("bank" to "897.50", "cash" to "200.00")

        undoLast()
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "cash" to "100.00")
    }

    @Test
    fun `the fee is on the form again, can be changed and taken away, and all of it undone`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()

        form { start(transactionId = "moved") }.apply {
            assertThat(uiState.value.fee).isEqualTo("2.50")
            onFeeChanged("4")
            saveIt()
        }
        room.assertBalances("bank" to "896.00", "cash" to "200.00")
        undoLast()
        room.assertBalances("bank" to "897.50", "cash" to "200.00")

        form { start(transactionId = "moved") }.apply {
            onFeeChanged("")
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "200.00")
        undoLast()
        assertThat(fee()!!.amount).isEqualTo(BigDecimal("2.50"))
        room.assertBalances("bank" to "897.50", "cash" to "200.00")
    }

    @Test
    fun `editing a fee opens its transfer`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        val fee = fee()!!
        form { start(transactionId = fee.id) }.apply {
            assertThat(uiState.value.type).isEqualTo(TransactionType.TRANSFER)
            assertThat(uiState.value.recordId).isEqualTo("moved")
            assertThat(uiState.value.amount).isEqualTo("100.00")
            onDescriptionChanged("For the market")
            saveIt()
        }
        assertThat(room.stored("moved").description).isEqualTo("For the market")
        assertThat(room.stored(fee.id).description).isEmpty()

        // Without its transfer it is an expense like any other
        room.transactions.updateTransaction(room.stored("moved").copy(isDeleted = true))
        form { start(transactionId = fee.id) }.apply {
            assertThat(uiState.value.type).isEqualTo(TransactionType.EXPENSE)
            assertThat(uiState.value.recordId).isEqualTo(fee.id)
        }
        Unit
    }

    @Test
    fun `a copy of a transfer costs the same again`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        form { start(repeatId = "moved") }.apply {
            assertThat(uiState.value.fee).isEqualTo("2.50")
            saveIt()
        }
        room.assertBalances("bank" to "795.00", "cash" to "300.00")

        // Also from the form in which it is edited
        form { start(transactionId = "moved") }.apply {
            repeat()
            saveIt()
        }
        assertThat(all().count { it.isTransferFee }).isEqualTo(3)
        room.assertBalances("bank" to "692.50", "cash" to "400.00")
    }

    @Test
    fun `a transfer that becomes an expense, or comes out of a savings goal, costs nothing`() = runBlocking {
        room.add(transfer("moved", "100.00", from = "bank", to = "cash"), BigDecimal("2.50")).getOrThrow()
        addGoal("500")
        form { start(transactionId = "moved") }.apply {
            onWalletSelected(wallets.getValue("goal"))
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "1000.00", "cash" to "200.00", "goal" to "400.00")
        undoLast()
        form { start(transactionId = "moved") }.apply {
            onTypeSelected(TransactionType.EXPENSE)
            saveIt()
        }
        assertThat(fee()).isNull()
        room.assertBalances("bank" to "900.00", "cash" to "100.00")
    }

    @Test
    fun `a fee that is no amount is reported next to its field`() = runBlocking {
        form { start(walletId = "bank", type = TransactionType.TRANSFER) }.apply {
            onAmountChanged("100")
            onFeeChanged("a lot")
            save()
            assertThat(uiState.value.feeError).isInstanceOf(UiText.Resource::class.java)
            assertThat((uiState.value.feeError as UiText.Resource).id).isEqualTo(R.string.error_amount_not_a_number)
            // For an expense nobody asks about it
            onTypeSelected(TransactionType.EXPENSE)
            saveIt()
        }
        room.assertBalances("bank" to "900.00")
    }

    // What arrives in another currency. One dollar is 0.90 euros

    private suspend fun addTrip() = room.addWallet("trip", "50.00", currency = "EUR")

    private fun transferForm(saved: SavedStateHandle = SavedStateHandle(), from: String = "bank") =
        form(saved) { start(walletId = from, type = TransactionType.TRANSFER) }

    @Test
    fun `what arrives follows the saved rate, and is saved as it stands on the form`() = runBlocking {
        addTrip()
        transferForm().apply {
            onDestinationSelected(wallets.getValue("trip"))
            assertThat(uiState.value.received).isEmpty()
            onAmountChanged("33.33")
            assertThat(uiState.value.received).isEqualTo("30.00")
            onAmountChanged("100")
            assertThat(uiState.value.received).isEqualTo("90.00")
            saveIt()
        }
        assertThat(all().single().destinationAmount).isEqualTo(BigDecimal("90.00"))
        room.assertBalances("bank" to "900.00", "trip" to "140.00")

        undoLast()
        assertThat(all()).isEmpty()
        room.assertBalances("bank" to "1000.00", "trip" to "50.00")
    }

    @Test
    fun `both rates are offered, and a transfer at the one that is not in use keeps it when it is corrected`() = runBlocking {
        addTrip()
        room.currencies.updateCurrency(room.currencies.getCurrencyByCode("EUR")!!.copy(secondRate = BigDecimal("0.7777")))
        transferForm().apply {
            onDestinationSelected(wallets.getValue("trip"))
            assertThat(uiState.value.arrivesAtBothRates).isNull()
            onAmountChanged("0.50")
            assertThat(uiState.value.received).isEqualTo("0.45")
            assertThat(uiState.value.arrivesAtBothRates).isEqualTo(BigDecimal("0.45") to BigDecimal("0.39"))
            onReceivedChanged("0.39")
            saveIt()
        }
        // 0.39 alone would make it 780.00
        val id = all().single().id
        form { start(transactionId = id) }.apply {
            onAmountChanged("1000")
            assertThat(uiState.value.received).isEqualTo("777.70")
        }
        Unit
    }

    @Test
    fun `whoever has tapped a rate keeps it when the amount is typed anew, also after Android has closed the app`() = runBlocking {
        addTrip()
        room.currencies.updateCurrency(room.currencies.getCurrencyByCode("EUR")!!.copy(secondRate = BigDecimal("0.7777")))
        val saved = SavedStateHandle()
        transferForm(saved).apply {
            onDestinationSelected(wallets.getValue("trip"))
            onAmountChanged("10")
            onReceivedChanged("7.78")
            onAmountChanged("")
            assertThat(uiState.value.received).isEmpty()
            onAmountChanged("100")
            assertThat(uiState.value.received).isEqualTo("77.77")
        }
        transferForm(saved.afterProcessDeath()).apply {
            assertThat(uiState.value.received).isEqualTo("77.77")
            onAmountChanged("200")
            assertThat(uiState.value.received).isEqualTo("155.54")
            // An amount of their own stays what it is
            onReceivedChanged("150")
            onAmountChanged("201")
            assertThat(uiState.value.received).isEqualTo("150")
            onReceivedChanged("156.32")
            saveIt()
        }
        assertThat(all().single().destinationAmount).isEqualTo(BigDecimal("156.32"))
    }

    @Test
    fun `what really arrived can be said, and put right later, and both balances follow`() = runBlocking {
        addTrip()
        transferForm().apply {
            onDestinationSelected(wallets.getValue("trip"))
            onAmountChanged("99")
            onReceivedChanged("88.50")
            // The user has said it, so it stays. A tap on the wallet that is chosen changes nothing either
            onAmountChanged("100")
            onWalletSelected(wallets.getValue("bank"))
            onDestinationSelected(wallets.getValue("trip"))
            assertThat(uiState.value.received).isEqualTo("88.50")
            onFeeChanged("2")
            saveIt()
        }
        room.assertBalances("bank" to "898.00", "trip" to "138.50")

        val id = all().single { it.type == TransactionType.TRANSFER }.id
        form { start(transactionId = id) }.apply {
            assertThat(uiState.value.received).isEqualTo("88.50")
            onReceivedChanged("88.05")
            withTimeout(5_000) { hasChanges.first { it } }
            // As it was, so there is nothing to lose
            onReceivedChanged("88.50")
            withTimeout(5_000) { hasChanges.first { !it } }
            onReceivedChanged("88.05")
            saveIt()
        }
        room.assertBalances("bank" to "898.00", "trip" to "138.05")
        undoLast()
        room.assertBalances("bank" to "898.00", "trip" to "138.50")
    }

    @Test
    fun `an edited transfer keeps the rate it has, until it goes to another wallet`() = runBlocking {
        addTrip()
        room.addWallet("hotel", "0.00", currency = "EUR")
        room.add(transfer("moved", "100.00", from = "bank", to = "trip").copy(destinationAmount = BigDecimal("80.00"))).getOrThrow()
        form { start(transactionId = "moved") }.apply {
            onAmountChanged("50")
            assertThat(uiState.value.received).isEqualTo("40.00")
            onDestinationSelected(wallets.getValue("hotel"))
            assertThat(uiState.value.received).isEqualTo("45.00")
            onDestinationSelected(wallets.getValue("trip"))
            assertThat(uiState.value.received).isEqualTo("40.00")
            saveIt()
        }
        room.assertBalances("bank" to "950.00", "trip" to "90.00", "hotel" to "0.00")
        undoLast()
        room.assertBalances("bank" to "900.00", "trip" to "130.00", "hotel" to "0.00")

        form { start(transactionId = "moved") }.apply {
            onDestinationSelected(wallets.getValue("hotel"))
            saveIt()
        }
        room.assertBalances("bank" to "900.00", "trip" to "50.00", "hotel" to "90.00")
        undoLast()
        room.assertBalances("bank" to "900.00", "trip" to "130.00", "hotel" to "0.00")
    }

    @Test
    fun `a change to something else leaves both amounts alone`() = runBlocking {
        addTrip()
        // With more decimals than the currency has now, and at a rate that nobody could work out again
        room.add(transfer("moved", "100.00", from = "bank", to = "trip").copy(destinationAmount = BigDecimal("81.2345"))).getOrThrow()
        form { start(transactionId = "moved") }.apply {
            onDescriptionChanged("Hotel")
            saveIt()
        }
        assertThat(room.stored("moved").description).isEqualTo("Hotel")
        assertThat(room.stored("moved").destinationAmount).isEqualTo(BigDecimal("81.2345"))
        room.assertBalances("bank" to "900.00", "trip" to "131.2345")
    }

    @Test
    fun `without a rate only the user knows what arrived`() = runBlocking {
        room.currencies.insertCurrency(Currency(code = "XYZ", name = "Points", symbol = "P", exchangeRateToDefault = BigDecimal.ZERO))
        room.addWallet("points", "0.00", currency = "XYZ")
        transferForm().apply {
            onDestinationSelected(wallets.getValue("points"))
            assertThat(uiState.value.hasRate).isFalse()
            save()
            // There is nothing to convert yet, so one thing is missing and not two
            assertThat(uiState.value.amountError).isNotNull()
            assertThat(uiState.value.receivedError).isNull()

            onAmountChanged("10")
            save()
            assertThat((uiState.value.receivedError as UiText.Resource).id).isEqualTo(R.string.error_amount_required)
            assertThat(all()).isEmpty()
            onReceivedChanged("77")
            saveIt()
        }
        room.assertBalances("bank" to "990.00", "points" to "77.00")
    }

    @Test
    fun `each amount has the decimals of its own wallet, whichever way the money goes`() = runBlocking {
        room.currencies.insertCurrency(
            Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.3"), decimals = 3)
        )
        room.addWallet("gulf", "5.000", currency = "KWD")
        addTrip()
        transferForm(from = "trip").apply {
            onDestinationSelected(wallets.getValue("gulf"))
            // Worth ten dollars
            onAmountChanged("9")
            assertThat(uiState.value.received).isEqualTo("3.000")
            onReceivedChanged("2.9855")
            save()
            assertThat(uiState.value.receivedError).isNotNull()
            onReceivedChanged("2.985")
            saveIt()
        }
        room.assertBalances("trip" to "41.00", "gulf" to "7.985", "bank" to "1000.00")
        undoLast()
        room.assertBalances("trip" to "50.00", "gulf" to "5.000", "bank" to "1000.00")
    }

    @Test
    fun `what was typed has to be an amount, and is not for another wallet`() = runBlocking {
        addTrip()
        room.addWallet("hotel", "0.00", currency = "EUR")
        transferForm().apply {
            onDestinationSelected(wallets.getValue("trip"))
            onAmountChanged("10")
            for (text in listOf("", "0", "abc")) {
                onReceivedChanged(text)
                save()
                assertWithMessage(text).that(uiState.value.receivedError).isNotNull()
                assertWithMessage(text).that(uiState.value.amountError).isNull()
            }
            assertThat(all()).isEmpty()

            onReceivedChanged("8.50")
            onDestinationSelected(wallets.getValue("hotel"))
            assertThat(uiState.value.received).isEqualTo("9.00")
            saveIt()
        }
        room.assertBalances("bank" to "990.00", "hotel" to "9.00", "trip" to "50.00")
    }

    @Test
    fun `within one currency nothing is asked, also after another wallet had been chosen`() = runBlocking {
        addTrip()
        transferForm().apply {
            onAmountChanged("100")
            onDestinationSelected(wallets.getValue("trip"))
            onReceivedChanged("1")
            onDestinationSelected(wallets.getValue("cash"))
            assertThat(uiState.value.isBetweenCurrencies).isFalse()
            saveIt()
        }
        assertThat(all().single().destinationAmount).isEqualTo(BigDecimal("100.00"))
        room.assertBalances("bank" to "900.00", "cash" to "200.00", "trip" to "50.00")
    }

    @Test
    fun `a copy goes at the rate of today`() = runBlocking {
        addTrip()
        room.add(transfer("moved", "100.00", from = "bank", to = "trip").copy(destinationAmount = BigDecimal("80.00"))).getOrThrow()
        form { start(repeatId = "moved") }.apply {
            assertThat(uiState.value.received).isEqualTo("90.00")
            saveIt()
        }
        room.assertBalances("bank" to "800.00", "trip" to "220.00")
    }

    @Test
    fun `all of a transfer is still known after Android has closed the app`() = runBlocking {
        addTrip()
        val saved = SavedStateHandle()
        val open: AddTransactionViewModel.() -> Unit = { start(walletId = "bank", type = TransactionType.TRANSFER) }
        form(saved, open).apply {
            onDestinationSelected(wallets.getValue("trip"))
            onAmountChanged("100")
            onReceivedChanged("88")
            onDescriptionChanged("For the trip")
            onDebtToggled(true)
        }
        form(saved.afterProcessDeath(), open).apply {
            assertThat(uiState.value.received).isEqualTo("88")
            saveIt()
        }
        assertThat(all().single().isDebt).isTrue()
        room.assertBalances("bank" to "900.00", "trip" to "138.00")
    }

    // Debts between the user's own wallets, and what a wallet holds

    @Test
    fun `a transfer can become a debt and stop being one, until it is settled`() = runBlocking {
        transferForm().apply {
            onDestinationSelected(wallets.getValue("cash"))
            onAmountChanged("100")
            onDebtToggled(true)
            save()
            assertThat((uiState.value.descriptionError as UiText.Resource).id).isEqualTo(R.string.error_description_required)
            onDescriptionChanged("Rent")
            saveIt()
        }
        val id = all().single().id
        form { start(transactionId = id) }.apply {
            assertThat(uiState.value.isDebt).isTrue()
            onDebtToggled(false)
            saveIt()
        }
        assertThat(room.stored(id).isDebt).isFalse()
        undoLast()
        assertThat(room.stored(id).isDebt).isTrue()

        SettleDebtUseCase(room.transactions, room.wallets, room.add, room.runner)(room.stored(id)).getOrThrow()
        assertThat(all()).hasSize(2)
        for (part in all()) {
            form { start(transactionId = part.id) }.apply { assertThat(uiState.value.canBeDebt).isFalse() }
        }
    }

    @Test
    fun `a wallet can be overdrawn, a savings goal can not`() = runBlocking<Unit> {
        addGoal("40.00")
        fun AddTransactionViewModel.assertTooMuch() {
            // Nothing is said about a balance below zero, because there will be none
            assertThat(uiState.value.overdraws).isFalse()
            save()
            assertThat((uiState.value.amountError as UiText.Resource).id).isEqualTo(R.string.error_goal_more_than_in_it)
        }
        transferForm(from = "goal").apply {
            onDestinationSelected(wallets.getValue("bank"))
            onAmountChanged("40.01")
            assertTooMuch()
            assertThat(all()).isEmpty()
            onAmountChanged("40")
            saveIt()
        }
        room.assertBalances("goal" to "0.00", "bank" to "1040.00")

        val id = all().single().id
        form { start(transactionId = id) }.apply {
            onAmountChanged("40.01")
            assertTooMuch()
            onAmountChanged("30")
            saveIt()
        }
        room.assertBalances("goal" to "10.00", "bank" to "1030.00")

        // One that a backup has brought like that can still get another description, but take no more
        suspend fun startsWith(difference: String) = room.wallets.getWalletById("goal")!!.let {
            it.copy(balance = it.balance + BigDecimal(difference), openingBalance = it.openingBalance + BigDecimal(difference))
        }
        room.wallets.updateWallet(startsWith("15.00"))
        room.add(transfer("late", "25.00", from = "goal", to = "bank")).getOrThrow()
        room.wallets.updateWallet(startsWith("-15.00"))
        form { start(transactionId = "late") }.apply {
            onDescriptionChanged("Hotel")
            saveIt()
        }
        assertThat(room.stored("late").description).isEqualTo("Hotel")
        form { start(transactionId = "late") }.apply {
            onAmountChanged("24")
            assertTooMuch()
        }
    }

    @Test
    fun `what the wallet holds stays current while the form is open`() = runBlocking<Unit> {
        transferForm(from = "cash").apply {
            onAmountChanged("100")
            assertThat(uiState.value.overdraws).isFalse()
            room.add(expense("shop", "0.01", from = "cash")).getOrThrow()
            assertThat(waitFor { it.overdraws }.available).isEqualTo(BigDecimal("99.99"))
        }
    }

    @Test
    fun `more than the wallet holds is pointed out, and an edited transfer is not counted twice`() = runBlocking<Unit> {
        transferForm(from = "cash").apply {
            onDestinationSelected(wallets.getValue("bank"))
            onAmountChanged("100")
            assertThat(uiState.value.overdraws).isFalse()
            onFeeChanged("0.01")
            assertThat(uiState.value.overdraws).isTrue()
            onFeeChanged("")
            saveIt()
        }
        room.assertBalances("cash" to "0.00", "bank" to "1100.00")

        val id = all().single().id
        form { start(transactionId = id) }.apply {
            assertThat(uiState.value.overdraws).isFalse()
            onAmountChanged("100.01")
            assertThat(uiState.value.overdraws).isTrue()
            // It is allowed all the same
            saveIt()
        }
        room.assertBalances("cash" to "-0.01", "bank" to "1100.01")

        // The other way round: without this transfer the bank has what it had before
        form { start(transactionId = id) }.apply {
            onWalletSelected(wallets.getValue("bank"))
            assertThat(uiState.value.destinationWallet!!.id).isEqualTo("cash")
            onAmountChanged("1000")
            assertThat(uiState.value.overdraws).isFalse()
            onAmountChanged("1000.01")
            assertThat(uiState.value.overdraws).isTrue()
        }
    }

    // Shared with friends

    private suspend fun open() = room.debts.getAll().first().associate { it.debt.person to it.remaining.toPlainString() }

    private suspend fun undoShared() = assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue()

    @Test
    fun `a dinner for three is entered, changed, paid by somebody else, repeated and undone`() = runBlocking<Unit> {
        form { start("cash", TransactionType.EXPENSE) }.apply {
            onAmountChanged("10")
            sharing.onShare()
            sharing.onAdd("Anna")
            // Nobody has tapped "Add" for this one
            sharing.onNameTyped(" Ben ")
            saveIt()
        }
        room.assertBalances("cash" to "90.00")
        assertThat(open()).containsExactly("Anna", "3.33", "Ben", "3.33")
        val id = all().single { it.sharedTotal != null }.id
        assertThat(room.stored(id).amount.toPlainString()).isEqualTo("3.34")

        form { start(transactionId = id) }.apply {
            assertThat(uiState.value.amount).isEqualTo("10.00")
            assertThat(uiState.value.sharing!!.way).isEqualTo(SharingWay.EQUALLY)
            assertThat(uiState.value.sharing!!.friends.map { it.name }).containsExactly("Anna", "Ben").inOrder()
            onAmountChanged("30")
            saveIt()
        }
        room.assertBalances("cash" to "70.00")
        assertThat(open()).containsExactly("Anna", "10.00", "Ben", "10.00")

        form { start(transactionId = id) }.apply {
            sharing.onPaidByOther(true)
            save()
            assertThat(uiState.value.sharingError).isNotNull()
            sharing.onPayerChanged("Ben")
            sharing.onPeople(3)
            saveIt()
        }
        room.assertBalances("cash" to "100.00")
        assertThat(open()).containsExactly("Ben", "10.00")
        undoShared()
        room.assertBalances("cash" to "70.00")
        assertThat(open()).containsExactly("Anna", "10.00", "Ben", "10.00")

        form { start(repeatId = id) }.saveIt()
        room.assertBalances("cash" to "40.00")
        undoShared()
        room.assertBalances("cash" to "70.00")
        assertThat(all().count { it.sharedTotal != null }).isEqualTo(1)
    }

    @Test
    fun `what somebody else has paid can be opened again, and be paid by the user after all`() = runBlocking<Unit> {
        form { start("cash", TransactionType.EXPENSE) }.apply {
            onAmountChanged("40")
            sharing.onShare()
            sharing.onPaidByOther(true)
            sharing.onPayerChanged("Ben")
            sharing.onCurrency(uiState.value.currencies.first { it.code == "EUR" })
            sharing.onMyPartChanged("12.50")
            saveIt()
        }
        val id = all().single().id
        assertThat(room.stored(id).originalCurrency).isEqualTo("EUR")
        room.assertBalances("cash" to "100.00", "bank" to "1000.00")

        form { start(transactionId = id) }.apply {
            assertThat(uiState.value.myPartText).isEqualTo("12.50")
            assertThat(uiState.value.unit!!.symbol).isEqualTo("€")
            sharing.onPaidByOther(false)
            assertThat(uiState.value.sourceWallet).isNotNull()
            onWalletSelected(wallets.getValue("bank"))
            sharing.onAdd("Ben")
            saveIt()
        }
        room.assertBalances("bank" to "960.00", "cash" to "100.00")
        assertThat(open()).containsExactly("Ben", "20.00")
    }

    @Test
    fun `categories that made up the whole make up the own part, and shares and amounts are kept`() = runBlocking<Unit> {
        form { start("bank", TransactionType.EXPENSE) }.apply {
            onAmountChanged("60")
            onCategorySelected(category("expense_food"))
            split.onSplit()
            split.onCategorySelected(1, category("expense_transport"))
            split.onAmountChanged(0, "40")
            sharing.onShare()
            sharing.onAdd("Anna")
            sharing.onWay(SharingWay.BY_SHARES)
            sharing.onShares(0, 2)
            saveIt()
        }
        val saved = all().single { it.sharedTotal != null }
        assertThat(saved.amount.toPlainString()).isEqualTo("20.00")
        assertThat(saved.parts.map { it.amount.toPlainString() }).containsExactly("13.33", "6.67").inOrder()
        assertThat(open()).containsExactly("Anna", "40.00")
        form { start(transactionId = saved.id) }.apply {
            assertThat(uiState.value.sharing!!.way).isEqualTo(SharingWay.BY_AMOUNTS)
            assertThat(uiState.value.sharing!!.friends.single().amount).isEqualTo("40.00")
        }
        room.assertBalances("bank" to "940.00")
    }

    @Test
    fun `a part smaller than what was paid back is refused on the form`() = runBlocking<Unit> {
        form { start("cash", TransactionType.EXPENSE) }.apply {
            onAmountChanged("30")
            sharing.onShare()
            sharing.onAdd("Anna")
            saveIt()
        }
        val debt = room.debts.getAll().first().single().debt
        room.people.addPayment(debt.id, BigDecimal("10.00"), 1L, null).getOrThrow()
        form { start(transactionId = debt.expenseId) }.apply {
            onAmountChanged("18")
            save()
            assertThat(uiState.value.sharingError).isEqualTo(UiText.Resource(com.youssefsolh.personalwallet.R.string.share_error_paid_back, listOf("Anna", UiText.Plain("$10.00"))))
            sharing.onStop()
            save()
            waitFor { it.message != null }
        }
        room.assertBalances("cash" to "70.00")
    }

    @Test
    fun `sharing survives that Android closes the app`() = runBlocking<Unit> {
        val handle = SavedStateHandle()
        form(handle) { start("cash", TransactionType.EXPENSE) }.apply {
            onAmountChanged("30")
            sharing.onShare()
            sharing.onAdd("Anna")
        }
        val again = form(handle.afterProcessDeath()) { start("cash", TransactionType.EXPENSE) }
        assertThat(again.uiState.value.sharing!!.friends.map { it.name }).containsExactly("Anna")
    }
}
