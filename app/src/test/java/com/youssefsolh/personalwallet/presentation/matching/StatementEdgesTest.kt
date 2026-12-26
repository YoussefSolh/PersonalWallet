package com.youssefsolh.personalwallet.presentation.matching

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.PickedFile
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.data.repository.EntryHistoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.matching.BankGroups
import com.youssefsolh.personalwallet.domain.matching.Doubt
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.MatchStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.SaveStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.UndoStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.UnclearGroup
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.income
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import com.youssefsolh.personalwallet.testutil.finish
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A file of the bank next to a wallet, from choosing it to undoing what came of it, on a real database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StatementEdgesTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val files: ImportFiles = mockk()
    private val savedEntries = SavedEntries()
    private val settings = MemorySettings()
    private val debts = room.debts
    private val loans = LoanRepositoryImpl(room.database.loanDao(), room.owner, room.runner)
    private val opened = mutableListOf<MatchViewModel>()
    private val uri = Uri.parse("content://files/statement.csv")

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        room.setUp()
        // So the wallet began long before the statement
        save(expense("old", "10.00", from = "bank", time = time.at("2026-01-05T12:00")))
    }

    @After
    fun tearDown() {
        opened.forEach { it.finish() }
        Dispatchers.resetMain()
        room.close()
    }

    private suspend fun save(transaction: Transaction) = room.add(transaction).getOrThrow()

    private fun at(day: Int) = time.at("2026-03-${day.toString().padStart(2, '0')}T12:00")

    private fun open(saved: SavedStateHandle = SavedStateHandle(), walletId: String = "bank") = MatchViewModel(
        files, room.currencies, room.wallets,
        MatchStatementUseCase(
            room.wallets, room.categories, room.currencies, room.transactions, ImportRepositoryImpl(room.database.importDao(), room.owner),
            EntryHistoryImpl(room.database.entryHistoryDao(), room.owner), room.list, { ImportSamples.builtInNames }, BankGroups(debts, loans)
        ),
        SaveStatementUseCase(room.transactions, room.wallets, room.add, room.update, room.runner),
        UndoStatementUseCase(room.transactions, room.wallets, room.delete, room.undoSaved, room.runner),
        ReadingMemoryStore(settings), savedEntries, ChoreSignal(), saved
    ).apply {
        opened += this
        start(walletId)
    }

    private fun MatchViewModel.read(text: String): MatchUiState {
        coEvery { files.read(any()) } returns Result.success(PickedFile("statement.csv", text.trimIndent().toByteArray()))
        openFile(uri)
        return settled()
    }

    private fun MatchViewModel.waitFor(condition: (MatchUiState) -> Boolean): MatchUiState =
        runBlocking { withTimeout(10_000) { uiState.first(condition) } }

    private fun MatchViewModel.settled() = waitFor { it.work == null && it.step != MatchStep.START }

    private fun MatchUiState.found() = result!!.settled.found.map { it.unit.ids.joinToString("+") }.sorted()
    private fun MatchUiState.missing() = result!!.settled.missing.map { it.line.text }
    private fun lineOf(state: MatchUiState, text: String) = state.result!!.settled.missing.first { it.line.text == text }.line.index

    private suspend fun all() = room.transactions.search(TransactionFilter(walletId = "bank")).first()

    private fun MatchViewModel.undo() = runBlocking { assertThat(savedEntries.notice.value!!.undo!!.act()).isTrue() }

    private val statement = """
        Date,Description,Amount,Balance
        02/03/2026,LIDL SAGT DANKE,-30.00,960.00
        04/03/2026,SALARY MARCH,500.00,1460.00
        15/03/2026,CORNER BAKERY,-4.50,1455.50
        16/03/2026,RENT,-600.00,855.50
    """

    private suspend fun wallet() {
        save(expense("Lidl", "30.00", from = "bank", time = at(1)))
        save(income("Pay", "500.00", to = "bank", time = at(4)))
        save(expense("Rent", "600.00", from = "bank", time = at(16)))

    }

    private fun MatchUiState.added() = result!!.settled.additions.map { "${it.line.text} ${it.line.change}" }

    @Test
    fun `what an earlier statement had is not on the next one again`() = runBlocking<Unit> {
        save(expense("bus9", "2.90", from = "bank", time = at(9)).copy(isChecked = true))
        save(expense("shop", "7.00", from = "bank", time = at(13)))
        room.wallets.updateWallet(room.wallets.getWalletById("bank")!!.copy(checkedUntil = LocalDays.number(at(10))))
        val state = open().read("Date,Description,Amount\n13/03/2026,SHOP,-7.00\n12/03/2026,BUS,-2.90\n16/03/2026,OTHER,-1.00\n")
        assertThat(state.found()).containsExactly("shop")
        assertThat(state.missing()).contains("BUS")
    }

    @Test
    fun `an answer does not add what is from before the wallet`() = runBlocking<Unit> {
        room.addWallet("new", "100.00")
        save(expense("shoes", "50.00", from = "new", time = at(18)))
        save(expense("tea", "7.00", from = "new", time = at(19)))
        val viewModel = open(walletId = "new")
        val state = viewModel.read("Date,Description,Amount\n14/03/2026,EARLIER,-50.00\n13/03/2026,EARLY,-3.00\n19/03/2026,TEA,-7.00\n")
        assertThat(state.missing()).isEmpty()
        val group = state.result!!.settled.open.single()
        viewModel.answerGroup(group.key, GroupAnswer())
        assertThat(viewModel.uiState.value.added()).isEmpty()
    }

    @Test
    fun `an answer does not make the other wallet forgotten`() = runBlocking<Unit> {
        save(expense("shoes", "50.00", from = "bank", time = at(3)))
        save(expense("tea", "7.00", from = "bank", time = at(1)))
        save(expense("dinner", "50.00", from = "cash", time = at(12)))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n01/03/2026,TEA,-7.00\n12/03/2026,PLACE,-50.00\n13/03/2026,Z,-1.00\n")
        val group = state.result!!.settled.open.single()
        viewModel.answerGroup(group.key, GroupAnswer())
        assertThat(viewModel.uiState.value.added()).doesNotContain("PLACE -50.00")
    }

    @Test
    fun `the rent that the bank takes a day early is there once`() = runBlocking<Unit> {
        save(expense("Lidl", "30.00", from = "bank", time = at(1)))
        room.recurring.insert(
            RecurringTransaction(
                id = "rent", amount = BigDecimal("600.00"), type = TransactionType.EXPENSE, description = "Rent", categoryId = "expense_rent",
                fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = at(16)
            )
        )
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n02/03/2026,LIDL,-30.00\n14/03/2026,RENT FLAT 4,-600.00\n")
        println("RENT doubt ${state.result!!.settled.missing.single().doubt} added ${state.added()}")
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        AddDueTransactionsUseCase(room.recurring, room.wallets, room.add, room.runner, FakeDailyWork())(at(16)).getOrThrow()
        assertThat(all().filter { it.amount.compareTo(BigDecimal(600)) == 0 }).hasSize(1)
    }

    @Test
    fun `an OFX file of a savings account with nothing but deposits`() = runBlocking<Unit> {
        room.addWallet("save", "1000.00")
        save(income("first", "10.00", to = "save", time = time.at("2026-01-05T12:00")))
        val state = open(walletId = "save").read(
            """
            OFXHEADER:100

            <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><CURDEF>USD<BANKTRANLIST>
            <STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20260302<TRNAMT>200.00<NAME>FROM CHECKING</STMTTRN>
            <STMTTRN><TRNTYPE>INT<DTPOSTED>20260331<TRNAMT>3.20<NAME>INTEREST</STMTTRN>
            </BANKTRANLIST><LEDGERBAL><BALAMT>1203.20</LEDGERBAL></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
            """
        )
        assertWithMessage("OFX step ${state.step}").that(state.result).isNotNull()
        assertThat(state.added()).containsExactly("FROM CHECKING 200.00", "INTEREST 3.20")
    }

    @Test
    fun `a transfer that the other wallet has as income`() = runBlocking<Unit> {
        save(expense("Lidl", "30.00", from = "bank", time = at(1)))
        save(income("From bank", "200.00", to = "cash", time = at(15)))
        val state = open().read("Date,Description,Amount\n02/03/2026,LIDL,-30.00\n15/03/2026,STANDING ORDER,-200.00\n")
        println("TRANSFER doubt ${state.result!!.settled.missing.single().doubt} added ${state.added()}")
        assertThat(state.added()).isEmpty()
    }
}
