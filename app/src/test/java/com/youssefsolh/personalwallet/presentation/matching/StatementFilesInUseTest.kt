package com.youssefsolh.personalwallet.presentation.matching

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.PickedFile
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.matching.Doubt
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.UnclearGroup
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanTerms
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.income
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.Statements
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
class StatementFilesInUseTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val files: ImportFiles = mockk()
    private val savedEntries = SavedEntries()
    private val settings = MemorySettings()
    private val vault = FakeKeyVault()
    private val debts = room.debts
    private val statements = Statements(room)
    private val loans = statements.loans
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
        statements.match, statements.save, statements.undo,
        ReadingMemoryStore(settings, vault), savedEntries, ChoreSignal(), saved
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

    private fun rule(id: String, amount: String, day: Int, asksFirst: Boolean = false) = RecurringTransaction(
        id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "Rent", categoryId = "expense_rent",
        fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = at(day), asksFirst = asksFirst
    )

    private fun MatchUiState.added() = result!!.settled.additions.map { it.line.text }
    private fun MatchUiState.doubtOf(text: String) = result!!.settled.missing.first { it.line.text == text }.doubt

    /** The likely answer to a line, which is what its button does. */
    private fun MatchViewModel.sayYes(text: String) {
        val state = uiState.value
        val line = lineOf(state, text)
        chooseTarget(line, state.result!!.statement.suggestions.getValue(line))
    }

    private fun MatchViewModel.saveAll() {
        save()
        waitFor { it.isSaved }
    }


    private fun MatchUiState.changes() = result!!.settled.let { s -> s.missing.map { it.line.text + " " + it.line.change.toPlainString() } }

    private fun entriesOf(text: String, charset: java.nio.charset.Charset = Charsets.UTF_8): List<String> {
        val file = OpenedFile.open(text.toByteArray(charset), null, emptyList(), at(20))
        val reading = file.findReading()
        val content = file.read(reading)
        return content.entries.map { "${java.text.SimpleDateFormat("yyyy-MM-dd").format(it.time)} ${it.kind} ${it.amount.toPlainString()} ${it.wallet.name}" } +
            content.unreadable.map { "x ${it.problem}" } + "sure ${reading.isSure} ${content.balances.values.map { it.toPlainString() }} ${content.unknownTypes}"
    }

    @Test
    fun `stopping when all is written already`() = runBlocking<Unit> {
        val reached = CompletableDeferred<Unit>()
        val slow = object : ReadingMemory {
            override suspend fun get(walletId: String): RememberedReading? = null
            override suspend fun set(walletId: String, reading: RememberedReading) { if (reached.complete(Unit)) CompletableDeferred<Unit>().await() }
        }
        val viewModel = MatchViewModel(
            files, room.currencies, room.wallets, statements.match, statements.save, statements.undo, slow, savedEntries, ChoreSignal(), SavedStateHandle()
        ).apply { opened += this; start("bank") }
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,SHOP,-60.00\n")
        viewModel.save()
        reached.await()
        delay(300)
        viewModel.goBack()
        val after = viewModel.uiState.value
        val offered = savedEntries.notice.value
        viewModel.save()
        viewModel.waitFor { it.isSaved || it.work == null }
        delay(300)
        assertWithMessage("step ${after.step} saved ${after.isSaved} notice $offered").that(all().count { it.description == "SHOP" }).isEqualTo(1)
    }

    @Test
    fun `income only in a new wallet, with the balance beside it`() = runBlocking<Unit> {
        room.addWallet("empty", "0.00")
        room.wallets.updateWallet(room.wallets.getWalletById("empty")!!.copy(createdAt = at(1)))
        val state = open(walletId = "empty").read("Date,Description,Amount,Balance\n2026-03-14,PAY,500.00,1500.00\n2026-03-15,GIFT,20.00,1520.00\n2026-03-16,INTEREST,3.00,1523.00\n")
        assertWithMessage("${state.step} ${state.result?.settled?.additions?.map { it.line.change }}").that(state.result?.settled?.additions.orEmpty().none { it.line.change.signum() < 0 }).isTrue()
    }

    @Test
    fun `a planned date that the daily work adds while it is saved`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 16))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,FLAT 4,-600.00\n")
        viewModel.sayYes("FLAT 4")
        val result = viewModel.uiState.value.result!!
        statements.addDue(at(17)).getOrThrow()
        val saved = statements.save(result.statement, result.settled, result.isChecked)
        assertWithMessage("$saved, ${state.step}").that(all().count { it.amount.compareTo(BigDecimal(600)) == 0 }).isEqualTo(1)
    }

    @Test
    fun `the account of last time is another one than in this file`() = runBlocking<Unit> {
        val first = open()
        first.read("Date,Description,Amount,Account\n2026-01-05,OLD,-10.00,DE11\n2026-03-14,SHOP,-6.00,DE11\n")
        first.saveAll()
        val state = open().read("Date,Description,Amount,Account\n2026-03-15,SAVED,60.00,DE22\n2026-03-16,FEE,-1.00,DE22\n")
        assertWithMessage("${state.added()} ${state.message}").that(state.result == null || state.message != null || state.added().isEmpty()).isTrue()
    }
}
