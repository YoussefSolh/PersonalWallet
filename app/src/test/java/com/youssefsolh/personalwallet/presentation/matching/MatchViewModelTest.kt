package com.youssefsolh.personalwallet.presentation.matching

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.importing.PickedFile
import com.youssefsolh.personalwallet.data.importing.ReadingMemoryStore
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.matching.Doubt
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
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
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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

    private fun open(saved: SavedStateHandle = SavedStateHandle(), walletId: String = "bank", memory: ReadingMemory = ReadingMemoryStore(settings, vault)) = MatchViewModel(
        files, room.currencies, room.wallets,
        statements.match, statements.save, statements.undo,
        memory, savedEntries, ChoreSignal(), saved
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
        room.shared.save(
            existing = null,
            expense = expense("Dinner", "15.00", from = "bank", time = at(10)).copy(sharedTotal = BigDecimal("45.00")),
            sharing = Sharing.PaidByMe(listOf(FriendPart("Ali", BigDecimal("15.00")), FriendPart("Mona", BigDecimal("15.00"))))
        ).getOrThrow()
        val lent = debts.getOfExpense("Dinner").map { it.debt.transactionId!! }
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
            listOf("Lidl"), (lent + "Dinner").sorted(), listOf("interest", "principal")
        )
        viewModel.save()
        viewModel.waitFor { it.isSaved }
        assertThat(all().filter { it.isChecked }).hasSize(6)

        viewModel.undo()
        assertThat(all().none { it.isChecked }).isTrue()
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

    // What is planned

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

    @Test
    fun `rent that the bank takes before its day is there once`() = runBlocking<Unit> {
        for (asksFirst in listOf(false, true)) {
            val id = "rent $asksFirst"
            val amount = if (asksFirst) "650.00" else "600.00"
            room.recurring.insert(rule(id, amount, day = 16, asksFirst))
            val viewModel = open()
            val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,FLAT 4,-$amount\n")
            val payment = (state.doubtOf("FLAT 4") as Doubt.Planned).payment
            assertThat(payment.day).isEqualTo(LocalDays.number(at(16)))
            assertThat(state.added()).isEmpty()
            // Without an answer nobody has checked everything
            assertThat(state.result!!.isChecked).isFalse()

            viewModel.sayYes("FLAT 4")
            viewModel.saveAll()
            statements.addDue(at(17)).getOrThrow()
            val booked = all().single { it.amount.compareTo(BigDecimal(amount)) == 0 }
            assertThat(booked.description).isEqualTo("Rent")
            assertThat(booked.isChecked).isTrue()
            assertThat(LocalDays.number(booked.timestamp)).isEqualTo(LocalDays.number(at(14)))
            assertThat(room.recurring.getById(id)!!.nextIndex).isEqualTo(1)

            viewModel.undo()
            assertThat(all().none { it.amount.compareTo(BigDecimal(amount)) == 0 }).isTrue()
            assertThat(room.recurring.getById(id)!!.nextIndex).isEqualTo(0)
            room.recurring.delete(id)
        }
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `it is also there once when the line is only marked`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 16))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,FLAT 4,-600.00\n")
        viewModel.chooseLine(lineOf(state, "FLAT 4"), isAdded = true)
        viewModel.saveAll()
        statements.addDue(at(17)).getOrThrow()
        room.assertBalances("bank" to "390.00")
    }

    @Test
    fun `whoever says that it is something else gets both`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 16))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,SOFA,-600.00\n")
        viewModel.chooseTarget(lineOf(state, "SOFA"), LineTarget.Category("expense_shopping"))
        viewModel.saveAll()
        statements.addDue(at(17)).getOrThrow()
        assertThat(all().filter { it.amount.compareTo(BigDecimal(600)) == 0 }.map { it.categoryId }).containsExactly("expense_shopping", "expense_rent")
    }

    @Test
    fun `two dates of one bill are answered one after the other, and taken back together`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 1, asksFirst = true).copy(frequency = RecurrenceFrequency.EVERY_TWO_WEEKS))
        val viewModel = open()
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-17,SECOND,-600.00\n2026-03-02,FIRST,-600.00\n")
        viewModel.sayYes("SECOND")
        viewModel.sayYes("FIRST")
        viewModel.saveAll()
        assertThat(room.recurring.getById("rent")!!.nextIndex).isEqualTo(2)
        assertThat(all().filter { it.description == "Rent" }.map { LocalDays.number(it.timestamp) }).containsExactly(LocalDays.number(at(17)), LocalDays.number(at(2)))
        viewModel.undo()
        assertThat(room.recurring.getById("rent")!!.nextIndex).isEqualTo(0)
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `the payment of a loan makes the loan smaller, and undoing it larger again`() = runBlocking<Unit> {
        val terms = LoanTerms(LoanKind.EQUAL_PAYMENTS, ratePerYear = BigDecimal("12"), payment = BigDecimal("220.00"), paymentsLeft = null)
        val loan = statements.loanUseCase.create(
            LoanDetails(name = "Car", currency = "USD", owed = BigDecimal("2000.00"), terms = terms, nextDueDay = LocalDays.number(at(16)), walletId = "bank"),
            now = at(1)
        ).getOrThrow().loanId
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,BANK LOAN,-220.00\n")
        assertThat(state.doubtOf("BANK LOAN")).isInstanceOf(Doubt.Planned::class.java)
        viewModel.sayYes("BANK LOAN")
        viewModel.saveAll()
        val payment = loans.getById(loan)!!.payments.single()
        assertThat(payment.principal + payment.interest).isEqualTo(BigDecimal("220.00"))
        assertThat(all().filter { it.isChecked }.map { it.id }).containsAtLeast(payment.transactionId, payment.interestTransactionId)
        room.assertBalances("bank" to "770.00")

        viewModel.undo()
        assertThat(loans.getById(loan)!!.payments).isEmpty()
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `what is paid into a savings group, and the pot`() = runBlocking<Unit> {
        val circle = SavingsCircle(
            id = "c", name = "Friday group", currency = "USD", contribution = BigDecimal("50.00"), frequency = RecurrenceFrequency.WEEKLY,
            startDay = LocalDays.number(at(9)), rounds = 4, walletId = "bank"
        )
        statements.circleUseCase.create(circle, listOf(CircleMember(id = "me", circleId = "c", name = "", isMe = true, place = 2)), upToDate = false, today = LocalDays.number(at(1)))
            .getOrThrow()
        val viewModel = open()
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-10,TO MONA,-50.00\n2026-03-17,FROM ALI,200.00\n2026-03-16,TO MONA 2,-50.00\n")
        listOf("TO MONA", "FROM ALI", "TO MONA 2").forEach { viewModel.sayYes(it) }
        viewModel.saveAll()
        room.assertBalances("bank" to "1090.00")
        val payments = statements.circles.getById("c")!!.payments
        assertThat(payments.map { it.round to it.direction }).containsExactly(
            1 to CirclePaymentDirection.PAID_IN, 2 to CirclePaymentDirection.PAID_IN, 2 to CirclePaymentDirection.GOT_POT
        )
        viewModel.undo()
        assertThat(statements.circles.getById("c")!!.payments).isEmpty()
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `a bill that costs something else than planned is there once, with what the bank took`() = runBlocking<Unit> {
        for (asksFirst in listOf(true, false)) {
            val id = "power $asksFirst"
            room.recurring.insert(rule(id, "80.00", day = 16, asksFirst).copy(description = "Electricity", categoryId = "expense_utilities"))
            val viewModel = open()
            val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,CITY ELECTRICITY 4711,-91.35\n")
            assertThat((state.doubtOf("CITY ELECTRICITY 4711") as Doubt.Planned).isLikely).isTrue()
            assertThat(state.added()).isEmpty()
            viewModel.sayYes("CITY ELECTRICITY 4711")
            viewModel.saveAll()
            statements.addDue(at(17)).getOrThrow()
            assertThat(all().single { it.description == "Electricity" }.amount).isEqualTo(BigDecimal("91.35"))
            // What is usual stays as it was, for this is no subscription
            assertThat(room.recurring.getById(id)!!.amount).isEqualTo(BigDecimal("80.00"))
            room.assertBalances("bank" to "898.65")
            viewModel.undo()
            room.assertBalances("bank" to "990.00")
            room.recurring.delete(id)
        }
    }

    @Test
    fun `one that was booked on its day takes over what the bank took`() = runBlocking<Unit> {
        room.recurring.insert(rule("water", "50.00", day = 10).copy(description = "Water", categoryId = "expense_utilities"))
        statements.addDue(at(11)).getOrThrow()
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-13,CITY WATER,-42.10\n")
        val group = state.result!!.settled.open.single()
        assertThat(group.reason).isEqualTo(UnclearGroup.Reason.OTHER_AMOUNT)
        viewModel.answerGroup(group.key, GroupAnswer(group.lines.map { it.index }.toSet(), group.units.map { it.ids.first() }.toSet()))
        viewModel.saveAll()
        room.assertBalances("bank" to "947.90")
        viewModel.undo()
        room.assertBalances("bank" to "940.00")
    }

    @Test
    fun `of two lines only one can be the payment`() = runBlocking<Unit> {
        room.recurring.insert(rule("power", "80.00", day = 16, asksFirst = true).copy(description = "Electricity"))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,ELECTRICITY A,-91.35\n2026-03-15,ELECTRICITY B,-70.00\n")
        val target = (state.doubtOf("ELECTRICITY A") as Doubt.Planned).also { assertThat(it.isLikely).isFalse() }.answer!!
        viewModel.chooseTarget(lineOf(state, "ELECTRICITY A"), target)
        viewModel.chooseTarget(lineOf(state, "ELECTRICITY B"), target)
        assertThat(viewModel.uiState.value.added()).containsExactly("ELECTRICITY B")
        viewModel.saveAll()
        assertThat(room.recurring.getById("power")!!.nextIndex).isEqualTo(1)
        room.assertBalances("bank" to "920.00")
    }

    @Test
    fun `the bill of a credit card is paid as a transfer`() = runBlocking<Unit> {
        room.wallets.insertWallet(
            Wallet(id = "card", name = "Gold", balance = BigDecimal.ZERO, currency = "USD", kind = WalletKind.CARD, statementDay = 1, dueDay = 15)
        )
        save(expense("Shoes", "120.00", from = "card", time = time.at("2026-02-20T12:00")))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,DIRECT DEBIT 0815,-120.00\n")
        assertThat((state.doubtOf("DIRECT DEBIT 0815") as Doubt.CardBill).bill.dueDay).isEqualTo(LocalDays.number(at(15)))
        assertThat(state.added()).isEmpty()
        viewModel.sayYes("DIRECT DEBIT 0815")
        viewModel.saveAll()
        room.assertBalances("bank" to "870.00", "card" to "0.00")
    }

    @Test
    fun `a date that was dealt with meanwhile does not use up the next one`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 16))
        val viewModel = open()
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,FLAT 4,-600.00\n")
        viewModel.sayYes("FLAT 4")
        val result = viewModel.uiState.value.result!!
        statements.answerBill.skip("rent", 0, at(15)).getOrThrow()
        // The page has noticed it by itself
        viewModel.waitFor { it.work == null && it.result!!.settled.missing.single().doubt == null }

        val saved = statements.save(result.statement, result.settled, isChecked = false)
        assertThat((saved.exceptionOrNull() as ImportException).failure).isEqualTo(ImportFailure.CHOICE_OUTDATED)
        assertThat(room.recurring.getById("rent")!!.nextIndex).isEqualTo(1)
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `stopping comes too late once everything is written`() = runBlocking<Unit> {
        val reached = CompletableDeferred<Unit>()
        val slow = object : ReadingMemory {
            override suspend fun get(walletId: String): RememberedReading? = null
            override suspend fun set(walletId: String, reading: RememberedReading) {
                reached.complete(Unit)
                delay(200)
            }
        }
        val viewModel = open(memory = slow)
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,SHOP,-60.00\n")
        viewModel.save()
        reached.await()
        viewModel.goBack()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        viewModel.save()
        assertThat(all().count { it.description == "SHOP" }).isEqualTo(1)
        viewModel.undo()
        room.assertBalances("bank" to "990.00")
    }

    @Test
    fun `lines in another currency are named, and keep it from being called checked`() = runBlocking<Unit> {
        wallet()
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount,Currency\n2026-03-02,LIDL,-30.00,USD\n2026-03-04,PAY,500.00,USD\n2026-03-05,MUSEUM,-20.00,EUR\n2026-03-16,RENT,-600.00,USD\n")
        assertThat(state.result!!.otherCurrencies).containsExactly("EUR", 1)
        assertThat(state.result.isChecked).isFalse()
        viewModel.chooseChecked(true)
        assertThat(viewModel.uiState.value.result!!.isChecked).isTrue()
    }

    @Test
    fun `a line dated years ahead is no day until which anything was checked`() = runBlocking<Unit> {
        wallet()
        statements.match.now = { at(20) }
        val state = open().read("Date,Description,Amount\n2026-03-02,LIDL,-30.00\n2026-03-16,RENT,-600.00\n2029-03-16,SLIP,-1.00\n")
        assertThat(state.result!!.checkedDay).isEqualTo(LocalDays.number(at(16)))
    }

    @Test
    fun `half of a transfer makes the wallet no older`() = runBlocking<Unit> {
        room.addWallet("new", "100.00")
        save(expense("Tea", "7.00", from = "new", time = at(10)))
        save(income("From new", "50.00", to = "cash", time = at(8)))
        val text = "Date,Description,Amount\n2026-03-09,BEFORE,-3.00\n2026-03-10,TEA,-7.00\n2026-03-12,TRANSFER,-50.00\n"
        val viewModel = open(walletId = "new")
        val state = viewModel.read(text)
        assertThat(state.doubtOf("TRANSFER")).isEqualTo(Doubt.OtherHalf("From new"))
        viewModel.sayYes("TRANSFER")
        viewModel.saveAll()
        assertThat(LocalDays.number(room.stored("From new").timestamp)).isEqualTo(LocalDays.number(at(12)))
        val again = open(walletId = "new").read(text)
        assertThat(again.result!!.settled.missing).isEmpty()
        assertThat(again.result.settled.beforeStart.map { it.text }).containsExactly("BEFORE")
    }

    @Test
    fun `another account than last time is asked about`() = runBlocking<Unit> {
        wallet()
        val first = open()
        first.read("Date,Description,Amount,Account\n2026-03-02,LIDL,-30.00,DE11\n2026-03-16,RENT,-600.00,DE11\n")
        first.saveAll()
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount,Account\n2026-03-15,SAVED,60.00,DE22\n2026-03-16,FEE,-1.00,DE22\n")
        assertThat(state.step).isEqualTo(MatchStep.ACCOUNT)
        assertThat(state.isOtherAccount).isTrue()
        viewModel.chooseAccount(FileWallet("DE22", "USD"))
        assertThat(viewModel.waitFor { it.step == MatchStep.RESULT && it.work == null }.missing()).containsExactly("FEE", "SAVED")
    }

    @Test
    fun `the user says which of two plans it is, and the other line gets the other one`() = runBlocking<Unit> {
        room.recurring.insert(rule("music", "10.00", day = 13).copy(description = "Music"))
        room.recurring.insert(rule("films", "10.00", day = 18).copy(description = "Films"))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,SHOP ONE,-10.00\n2026-03-17,SHOP TWO,-10.00\n")
        val music = LineTarget.RuleDate("music", 0)
        val films = LineTarget.RuleDate("films", 0)
        fun targets() = viewModel.uiState.value.result!!.settled.let { settled -> settled.missing.associate { it.line.text to settled.targetOf(it.line) } }
        assertThat(targets()).containsExactly("SHOP ONE", music, "SHOP TWO", films)
        viewModel.chooseTarget(lineOf(state, "SHOP ONE"), films)
        viewModel.chooseLine(lineOf(state, "SHOP TWO"), isAdded = true)
        assertThat(targets()).containsExactly("SHOP ONE", films, "SHOP TWO", music)
        viewModel.saveAll()
        statements.addDue(at(19)).getOrThrow()
        assertThat(all().filter { it.amount.compareTo(BigDecimal.TEN) == 0 && it.id != "old" }).hasSize(2)
    }

    @Test
    fun `purchases without a sign are asked about where too little is found to tell`() = runBlocking<Unit> {
        room.addWallet("new", "0.00")
        room.wallets.updateWallet(room.wallets.getWalletById("new")!!.copy(createdAt = at(1)))
        val rows = "2026-03-14,BOOKS,12.00\n2026-03-15,SHOES,40.00\n2026-03-16,PAYMENT,-50.00\n"
        val viewModel = open(walletId = "new")
        assertThat(viewModel.read("Date,Description,Amount\n$rows").step).isEqualTo(MatchStep.COLUMNS)
        viewModel.choosePlainIsExpense(true)
        viewModel.finishColumns()
        val state = viewModel.waitFor { it.step == MatchStep.RESULT && it.work == null }
        assertThat(state.result!!.settled.missing.associate { it.line.text to it.line.change.signum() }).containsExactly("BOOKS", -1, "SHOES", -1, "PAYMENT", 1)

        // The balance beside it says it as well, and so does a minus on most of them
        val withBalance = "Date,Description,Amount,Balance\n2026-03-14,PAY,500.00,1500.00\n2026-03-15,GIFT,20.00,1520.00\n2026-03-16,TEA,-3.00,1517.00\n"
        assertThat(open(walletId = "new").read(withBalance).step).isEqualTo(MatchStep.RESULT)
        assertThat(open(walletId = "new").read("Date,Description,Amount\n2026-03-14,PAY,500.00\n2026-03-15,TEA,-3.00\n2026-03-16,TEA,-4.00\n").step)
            .isEqualTo(MatchStep.RESULT)
    }

    // Earlier statements and other wallets

    @Test
    fun `what an earlier statement had is not on the next one again`() = runBlocking<Unit> {
        save(expense("bus9", "2.90", from = "bank", time = at(9)).copy(isChecked = true))
        save(expense("shop", "7.00", from = "bank", time = at(13)))
        room.wallets.updateWallet(room.wallets.getWalletById("bank")!!.copy(checkedUntil = LocalDays.number(at(10))))
        val next = open().read("Date,Description,Amount\n13/03/2026,SHOP,-7.00\n12/03/2026,BUS,-2.90\n16/03/2026,OTHER,-1.00\n")
        assertThat(next.found()).containsExactly("shop")
        assertThat(next.added()).containsExactly("OTHER", "BUS")
        // A file that reaches back finds it, and nothing twice
        val overlapping = open().read("Date,Description,Amount\n10/03/2026,BUS,-2.90\n13/03/2026,SHOP,-7.00\n12/03/2026,BUS,-2.90\n16/03/2026,OTHER,-1.00\n")
        assertThat(overlapping.found()).containsExactly("bus9", "shop")
        assertThat(overlapping.result!!.settled.additions.map { it.line.day }).containsExactly(LocalDays.number(at(12)), LocalDays.number(at(16)))
    }

    @Test
    fun `the same file twice adds nothing the second time`() = runBlocking<Unit> {
        wallet()
        // One question stays open, so the wallet is not called checked
        save(expense("Tea", "3.50", from = "bank", time = at(2)))
        val text = statement + "        16/03/2026,CAFE,-3.50,852.00\n        16/03/2026,CAFE,-3.50,848.50\n"
        val first = open()
        first.read(text)
        first.saveAll()
        val again = open().read(text)
        assertThat(again.added()).isEqualTo(emptyList<String>())
    }

    @Test
    fun `no answer adds what is from before the wallet`() = runBlocking<Unit> {
        room.addWallet("new", "100.00")
        save(expense("shoes", "50.00", from = "new", time = at(18)))
        save(expense("tea", "7.00", from = "new", time = at(19)))
        val viewModel = open(walletId = "new")
        val state = viewModel.read("Date,Description,Amount\n14/03/2026,EARLIER,-50.00\n13/03/2026,EARLY,-3.00\n19/03/2026,TEA,-7.00\n")
        viewModel.answerGroup(state.result!!.settled.open.single().key, GroupAnswer())
        val settled = viewModel.uiState.value.result!!.settled
        assertThat(settled.missing).isEmpty()
        assertThat(settled.beforeStart.map { it.text }).containsExactly("EARLY", "EARLIER")
    }

    @Test
    fun `an answer keeps the hint about the other wallet`() = runBlocking<Unit> {
        save(expense("shoes", "50.00", from = "bank", time = at(3)))
        save(expense("tea", "7.00", from = "bank", time = at(1)))
        save(expense("dinner", "50.00", from = "cash", time = at(12)))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n01/03/2026,TEA,-7.00\n12/03/2026,PLACE,-50.00\n13/03/2026,Z,-1.00\n")
        viewModel.answerGroup(state.result!!.settled.open.single().key, GroupAnswer())
        assertThat(viewModel.uiState.value.doubtOf("PLACE")).isEqualTo(Doubt.OtherWallet("dinner"))
        assertThat(viewModel.uiState.value.added()).containsExactly("Z")
    }

    @Test
    fun `what the other wallet has as income becomes one transfer`() = runBlocking<Unit> {
        save(income("From bank", "200.00", to = "cash", time = at(15)))
        val viewModel = open()
        val state = viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,STANDING ORDER,-200.00\n")
        assertThat(state.doubtOf("STANDING ORDER")).isEqualTo(Doubt.OtherHalf("From bank"))
        assertThat(state.added()).isEmpty()
        viewModel.sayYes("STANDING ORDER")
        viewModel.saveAll()
        val transfer = room.stored("From bank")
        assertThat(transfer.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(transfer.isChecked).isTrue()
        room.assertBalances("bank" to "790.00", "cash" to "300.00")

        viewModel.undo()
        assertThat(room.stored("From bank").type).isEqualTo(TransactionType.INCOME)
        room.assertBalances("bank" to "990.00", "cash" to "300.00")
    }

    @Test
    fun `an OFX file with nothing but deposits`() = runBlocking<Unit> {
        val state = open().read(
            "<OFX><STMTRS><CURDEF>USD<STMTTRN><DTPOSTED>20260302<TRNAMT>200.00<NAME>FROM CHECKING</STMTTRN>" +
                "<STMTTRN><DTPOSTED>20260331<TRNAMT>3.20<NAME>INTEREST</STMTTRN></STMTRS></OFX>"
        )
        assertThat(state.result!!.settled.additions.map { it.line.change }).containsExactly(BigDecimal("3.20"), BigDecimal("200.00"))
    }
}
