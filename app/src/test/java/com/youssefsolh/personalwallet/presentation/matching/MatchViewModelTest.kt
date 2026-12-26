package com.youssefsolh.personalwallet.presentation.matching

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.importing.PickedFile
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.data.repository.EntryHistoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.PersonDebtRepositoryImpl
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
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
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
class MatchViewModelTest {

    @get:Rule
    val time = FixedTime()

    private val room = RoomWallet()
    private val files: ImportFiles = mockk()
    private val savedEntries = SavedEntries()
    private val settings = MemorySettings()
    private val debts = PersonDebtRepositoryImpl(room.database.personDebtDao(), room.owner, room.runner)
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

    @Test
    fun `what is missing is added, what was found is marked, and all of it can be undone`() = runBlocking<Unit> {
        wallet()
        // The category of the last time
        save(expense("Bakery", "3.00", from = "cash", time = time.at("2026-02-01T12:00")).copy(categoryId = "expense_coffee"))
        val viewModel = open()
        val state = viewModel.read(statement)

        assertThat(state.step).isEqualTo(MatchStep.RESULT)
        assertThat(state.found()).containsExactly("Lidl", "Pay", "Rent")
        assertThat(state.missing()).containsExactly("CORNER BAKERY")
        val result = state.result!!
        assertThat(result.settled.additions.single().target).isEqualTo(LineTarget.Category("expense_coffee"))
        assertThat(result.balance.here.toPlainString()).isEqualTo("855.50")
        assertThat(result.balance.isEqual).isTrue()
        assertThat(result.isChecked).isTrue()

        viewModel.save()
        viewModel.waitFor { it.isSaved }
        room.assertBalances("bank" to "855.50", "cash" to "97.00")
        val after = all()
        assertThat(after.filter { it.isChecked }.map { it.description }).containsExactly("Lidl", "Pay", "Rent", "CORNER BAKERY")
        assertThat(LocalDays.number(after.first { it.description == "CORNER BAKERY" }.timestamp)).isEqualTo(LocalDays.number(at(15)))
        assertThat(room.wallets.getWalletById("bank")!!.checkedUntil).isEqualTo(LocalDays.number(at(16)))

        viewModel.undo()
        room.assertBalances("bank" to "860.00", "cash" to "97.00")
        assertThat(all().none { it.isChecked }).isTrue()
        assertThat(room.wallets.getWalletById("bank")!!.checkedUntil).isNull()
    }

    @Test
    fun `nothing is saved before the user says so, and a line can be left out`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        val state = viewModel.read(statement)
        room.assertBalances("bank" to "860.00")

        viewModel.chooseLine(lineOf(state, "CORNER BAKERY"), isAdded = false)
        val without = viewModel.uiState.value.result!!
        assertThat(without.settled.additions).isEmpty()
        assertThat(without.balance.difference!!.toPlainString()).isEqualTo("-4.50")
        // The balances don't agree, so the user has to say that it is checked all the same
        assertThat(without.isChecked).isFalse()
        viewModel.chooseChecked(true)
        assertThat(viewModel.uiState.value.result!!.isChecked).isTrue()
    }

    @Test
    fun `an earlier day never takes the place of a later one`() = runBlocking<Unit> {
        wallet()
        room.wallets.updateWallet(room.wallets.getWalletById("bank")!!.copy(checkedUntil = LocalDays.number(at(20))))
        val viewModel = open()
        assertThat(viewModel.read(statement).result!!.checkedDay).isNull()
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        assertThat(room.wallets.getWalletById("bank")!!.checkedUntil).isEqualTo(LocalDays.number(at(20)))
    }

    @Test
    fun `a question is answered, and can be asked again`() = runBlocking<Unit> {
        save(expense("Tea", "3.50", from = "bank", time = at(2)))
        save(expense("Coffee", "3.50", from = "bank", time = at(3)))
        save(expense("Anchor", "1.00", from = "bank", time = at(1)))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n01/03/2026,X,-1.00\n13/03/2026,Y,-2.00\n03/03/2026,CAFE,-3.50\n")
        val group = state.result!!.settled.open.single()
        assertThat(group.reason).isEqualTo(UnclearGroup.Reason.SAME_AMOUNT)
        assertThat(state.result.isChecked).isFalse()

        viewModel.answerGroup(group.key, GroupAnswer(group.lines.map { it.index }.toSet(), setOf("Coffee")))
        val answered = viewModel.uiState.value
        assertThat(answered.found()).containsExactly("Anchor", "Coffee")
        assertThat(answered.result!!.settled.onlyHere.map { it.unit.ids.single() }).containsExactly("Tea")

        viewModel.askAgain()
        assertThat(viewModel.uiState.value.result!!.settled.open).hasSize(1)
    }

    @Test
    fun `the bank's rate is taken over, and undone`() = runBlocking<Unit> {
        room.addWallet("trip", "500.00", currency = "EUR")
        save(transfer("exchange", "100.00", from = "trip", to = "bank", time = at(2)))
        val arrived = room.stored("exchange").destinationAmount!!
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n01/03/2026,X,-1.00\n03/03/2026,FROM EUR ACCOUNT,109.80\n")
        // Nothing was found for sure, so the columns come first
        assertThat(state.step).isEqualTo(MatchStep.COLUMNS)
        viewModel.finishColumns()
        val group = viewModel.waitFor { it.work == null && it.step == MatchStep.RESULT }.result!!.settled.open.single()
        assertThat(group.reason).isEqualTo(UnclearGroup.Reason.OTHER_RATE)

        viewModel.answerGroup(group.key, GroupAnswer(group.lines.map { it.index }.toSet(), setOf("exchange")))
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        assertThat(room.stored("exchange").destinationAmount).isEqualTo(BigDecimal("109.80"))
        assertThat(room.stored("exchange").amount).isEqualTo(BigDecimal("100.00"))
        assertThat(room.stored("exchange").isChecked).isTrue()
        room.assertBalances("trip" to "400.00", "bank" to "1098.80", "cash" to "100.00")

        viewModel.undo()
        assertThat(room.stored("exchange").destinationAmount).isEqualTo(arrived)
        assertThat(room.stored("exchange").isChecked).isFalse()
    }

    @Test
    fun `a line becomes a transfer with another wallet`() = runBlocking<Unit> {
        wallet()
        room.addWallet("savings account", "50.00")
        val viewModel = open()
        val state = viewModel.read("$statement        17/03/2026,TO SAVINGS ACCOUNT,-55.50,800.00")
        val line = lineOf(state, "TO SAVINGS ACCOUNT")
        // The app points it out and leaves the decision to the user
        assertThat(state.result!!.statement.namedWallets).containsExactly(line, "savings account")
        assertThat(state.result.settled.additions.map { it.line.index }).doesNotContain(line)

        viewModel.chooseTarget(line, LineTarget.Transfer("savings account"))
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        room.assertBalances("bank" to "800.00", "savings account" to "105.50", "cash" to "100.00")
        assertThat(all().first { it.description == "TO SAVINGS ACCOUNT" }.categoryId).isEqualTo(SystemCategories.TRANSFER)
    }

    @Test
    fun `an entry in another wallet, and a line from the time before the wallet`() = runBlocking<Unit> {
        wallet()
        save(expense("Bread", "4.50", from = "cash", time = at(14)))
        val viewModel = open()
        val state = viewModel.read(statement.replace("Balance\n", "Balance\n        02/01/2026,EARLIER,-7.00,990.00\n"))
        assertThat(state.result!!.settled.missing.single().doubt).isEqualTo(Doubt.OtherWallet("Bread"))
        assertThat(state.result.settled.additions).isEmpty()
        assertThat(state.result.statement.match.beforeStart.map { it.text }).containsExactly("EARLIER")
    }

    @Test
    fun `a shared bill and a loan payment are one line each`() = runBlocking<Unit> {
        wallet()
        save(expense("Dinner", "15.00", from = "bank", time = at(10)).copy(sharedTotal = BigDecimal("45.00")))
        for (friend in listOf("Ali", "Mona")) {
            save(expense("lent-$friend", "15.00", from = "bank", time = at(10)).copy(categoryId = SystemCategories.DEBT_LENT))
            debts.insertDebt(
                PersonDebt(
                    id = "debt-$friend", person = friend, direction = DebtDirection.LENT, amount = BigDecimal("15.00"), currency = "USD",
                    date = at(10), transactionId = "lent-$friend", expenseId = "Dinner"
                )
            )
        }
        save(expense("principal", "200.00", from = "bank", time = at(11)).copy(categoryId = SystemCategories.LOAN_REPAID))
        save(expense("interest", "20.00", from = "bank", time = at(11)))
        loans.insert(
            Loan(
                id = "loan", name = "Car", currency = "USD", owedAtStart = BigDecimal("5000"), startedOn = 0, firstDueDay = 1,
                kind = LoanKind.EQUAL_PAYMENTS, payment = BigDecimal("220.00")
            )
        )
        loans.insertPayment(
            LoanPayment(
                id = "p", loanId = "loan", day = LocalDays.number(at(11)), principal = BigDecimal("200.00"), interest = BigDecimal("20.00"),
                transactionId = "principal", interestTransactionId = "interest"
            )
        )
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-03-02,LIDL,-30.00\n2026-03-11,RESTAURANT,-45.00\n2026-03-12,CAR LOAN,-220.00\n")
        assertThat(state.found().map { it.split("+").sorted() }).containsExactly(
            listOf("Lidl"), listOf("Dinner", "lent-Ali", "lent-Mona"), listOf("interest", "principal")
        )
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        assertThat(all().filter { it.isChecked }).hasSize(6)
    }

    @Test
    fun `the columns are asked for once, and remembered for the next statement`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        // Which day 02_03 is, nobody can know
        val unclear = "When it was;What;How much\n02/03/2026;LIDL;-30.00\n04/03/2026;SALARY;500.00\n"
        assertThat(viewModel.read(unclear).step).isEqualTo(MatchStep.COLUMNS)
        viewModel.chooseColumn(ImportField.DESCRIPTION, 1)
        viewModel.waitFor { it.columns?.reading?.columns?.get(ImportField.DESCRIPTION) == 1 }
        viewModel.finishColumns()
        assertThat(viewModel.waitFor { it.step == MatchStep.RESULT && it.work == null }.found()).containsExactly("Lidl", "Pay")
        viewModel.save()
        viewModel.waitFor { it.isSaved }

        val next = open()
        assertThat(next.read(unclear).step).isEqualTo(MatchStep.RESULT)
        // Another table of the same bank is a new one
        assertThat(next.read(unclear.replace("What;", "What else;")).step).isEqualTo(MatchStep.COLUMNS)
        // Nothing of the statement itself is kept
        assertThat(settings.data.value.asMap().values.joinToString()).doesNotContain("LIDL")
    }

    @Test
    fun `signs the other way round are noticed`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n02/03/2026,LIDL,30.00\n04/03/2026,PAY,-500.00\n16/03/2026,RENT,600.00\n")
        assertThat(state.found()).containsExactly("Lidl", "Pay", "Rent")
    }

    @Test
    fun `one of several accounts is chosen`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        val file = "Account,Date,Description,Amount\nGiro,02/03/2026,LIDL,-30.00\nExtra,13/03/2026,INTEREST,5.00\nGiro,16/03/2026,RENT,-600.00\n"
        val state = viewModel.read(file)
        assertThat(state.step).isEqualTo(MatchStep.ACCOUNT)
        assertThat(state.accounts.mapKeys { it.key.name }).containsExactly("Giro", 2, "Extra", 1)
        viewModel.chooseAccount(FileWallet("Giro", "USD"))
        assertThat(viewModel.waitFor { it.step == MatchStep.RESULT && it.work == null }.found()).containsExactly("Lidl", "Rent")
        viewModel.save()
        viewModel.waitFor { it.isSaved }

        // The next time it is known, without its name being kept
        assertThat(open().read(file).found()).containsExactly("Lidl", "Rent")
        assertThat(settings.data.value.asMap().values.joinToString()).doesNotContain("Giro")
    }

    @Test
    fun `a file in another currency is explained`() = runBlocking<Unit> {
        wallet()
        val state = open().read("Date,Description,Amount,Currency\n2026-03-02,LIDL,-30.00,EUR\n")
        assertThat(state.step).isEqualTo(MatchStep.COLUMNS)
        assertThat(state.message).isEqualTo(uiText(R.string.match_other_currency, "EUR", "USD"))
    }

    @Test
    fun `an entry that is deleted meanwhile is looked for again`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        viewModel.read(statement)
        room.delete(room.stored("Lidl")).getOrThrow()
        val after = viewModel.waitFor { it.work == null && it.found().size == 2 }
        assertThat(after.missing()).containsExactly("CORNER BAKERY", "LIDL SAGT DANKE")
    }

    @Test
    fun `answers are there again after Android has closed the app`() = runBlocking<Unit> {
        wallet()
        val saved = SavedStateHandle()
        val before = open(saved)
        val state = before.read(statement)
        before.chooseLine(lineOf(state, "CORNER BAKERY"), isAdded = false)

        val after = open(saved.afterProcessDeath()).settled()
        assertThat(after.step).isEqualTo(MatchStep.RESULT)
        assertThat(after.result!!.settled.additions).isEmpty()
        assertThat(after.hasAnswers).isTrue()
    }

    @Test
    fun `an OFX file needs no questions`() = runBlocking<Unit> {
        wallet()
        val state = open().read(
            """
            OFXHEADER:100

            <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><CURDEF>USD<BANKTRANLIST>
            <STMTTRN><DTPOSTED>20260302<TRNAMT>-30.00<NAME>LIDL</STMTTRN>
            <STMTTRN><DTPOSTED>20260304<TRNAMT>500.00<NAME>PAY</STMTTRN>
            </BANKTRANLIST><LEDGERBAL><BALAMT>1460.00</LEDGERBAL></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
            """
        )
        assertThat(state.found()).containsExactly("Lidl", "Pay")
        assertThat(state.result!!.balance.isEqual).isTrue()
    }

    @Test
    fun `income is never added as spending`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        viewModel.read(statement.replace("CORNER BAKERY,-4.50,1455.50", "MONEY BACK,4.50,1464.50").replace("855.50", "864.50"))
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        val added = all().first { it.description == "MONEY BACK" }
        assertThat(added.type).isEqualTo(TransactionType.INCOME)
        assertThat(added.categoryId).isEqualTo("income_other")
        room.assertBalances("bank" to "864.50", "cash" to "100.00")
    }
}
