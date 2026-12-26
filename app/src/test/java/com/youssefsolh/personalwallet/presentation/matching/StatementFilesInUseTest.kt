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
    fun `credits marked with Cr where purchases have no mark`() = runBlocking<Unit> {
        assertThat(entriesOf("Date,Description,Amount\n14/03/2026,SHOP,\"1,250.00\"\n15/03/2026,PAYMENT RECEIVED,\"5,000.00 Cr\"\n16/03/2026,CAFE,80.00\n"))
            .containsAtLeast("2026-03-14 EXPENSE 1250.00 ", "2026-03-15 INCOME 5000.00 ", "2026-03-16 EXPENSE 80.00 ")
    }

    @Test
    fun `letters D and C behind the amount`() = runBlocking<Unit> {
        assertThat(entriesOf("Data;Histórico;Valor\n14/03/2026;COMPRA;1.250,00 D\n15/03/2026;SALARIO;5.000,00 C\n16/03/2026;CAFE;80,00 D\n"))
            .containsAtLeast("2026-03-14 EXPENSE 1250.00 ", "2026-03-15 INCOME 5000.00 ", "2026-03-16 EXPENSE 80.00 ")
    }

    @Test
    fun `a transfer without a minus and without another account`() = runBlocking<Unit> {
        val read = entriesOf("Date,Type,Description,Amount\n14/03/2026,Debit,SHOP,12.50\n15/03/2026,Transfer,TO LANDLORD,600.00\n16/03/2026,Credit,PAY,900.00\n")
        assertWithMessage(read.toString()).that(read).doesNotContain("2026-03-15 INCOME 600.00 ")
    }

    @Test
    fun `one minus among words nobody knows`() = runBlocking<Unit> {
        val read = entriesOf("Date,Type,Description,Amount\n14/03/2026,POS,SHOP,12.50\n15/03/2026,POS,BAKER,6.00\n16/03/2026,ATM,CASH,90.00\n17/03/2026,POS,SHOP,-2.00\n")
        assertWithMessage(read.toString()).that(read).doesNotContain("2026-03-14 INCOME 12.50 ")
    }

    @Test
    fun `lines that were turned down or taken back`() = runBlocking<Unit> {
        val state = open().read(
            """
            Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance
            CARD_PAYMENT,Current,2026-03-02 10:00:00,2026-03-03 09:00:00,Shop,-10.00,0.00,USD,COMPLETED,90.00
            CARD_PAYMENT,Current,2026-03-04 10:00:00,,Hotel,-50.00,0.00,USD,REVERTED,
            CARD_PAYMENT,Current,2026-03-05 10:00:00,,Kiosk,-7.00,0.00,USD,DECLINED,
            ATM,Current,2026-03-06 10:00:00,2026-03-06 10:00:00,Cash,-20.00,1.50,USD,COMPLETED,68.50
            CARD_PAYMENT,Current,2026-03-07 10:00:00,2026-03-08 09:00:00,Cafe,-3.00,0.00,USD,COMPLETED,65.50
            """
        )
        assertWithMessage(state.step.toString()).that(state.result).isNotNull()
        assertWithMessage(state.changes().toString()).that(state.added()).containsNoneOf("Hotel", "Kiosk")
    }

    @Test
    fun `a fee in a column of its own`() = runBlocking<Unit> {
        val state = open().read(
            """
            Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance
            CARD_PAYMENT,Current,2026-03-02 10:00:00,2026-03-03 09:00:00,Shop,-10.00,0.00,USD,COMPLETED,90.00
            ATM,Current,2026-03-06 10:00:00,2026-03-06 10:00:00,Cash,-20.00,1.50,USD,COMPLETED,68.50
            CARD_PAYMENT,Current,2026-03-07 10:00:00,2026-03-08 09:00:00,Cafe,-3.00,0.00,USD,COMPLETED,65.50
            """
        )
        val result = state.result!!
        assertWithMessage("${state.changes()} stated ${result.statement.statedBalance} unreadable ${result.unreadableCount}")
            .that(result.settled.additions.sumOf { it.line.change }.toPlainString()).isEqualTo("-34.50")
    }

    @Test
    fun `two accounts that end in the same four signs`() = runBlocking<Unit> {
        fun account(number: String, type: String, name: String) =
            "<STMTRS><CURDEF>USD<BANKACCTFROM><BANKID>1<ACCTID>$number<ACCTTYPE>$type</BANKACCTFROM><BANKTRANLIST>" +
                "<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20260302<TRNAMT>-5.00<FITID>1<NAME>$name</STMTTRN></BANKTRANLIST></STMTRS>"
        val state = open().read("<OFX>" + account("1001-0001", "CHECKING", "ONE") + account("1002-0001", "SAVINGS", "TWO") + "</OFX>")
        assertWithMessage(state.result?.settled?.additions?.map { it.line.text }.toString()).that(state.step).isEqualTo(MatchStep.ACCOUNT)
    }

    @Test
    fun `lines in another currency are not passed over in silence`() = runBlocking<Unit> {
        val state = open().read("Date,Description,Amount,Currency\n14/03/2026,SHOP,-12.50,USD\n15/03/2026,PARIS METRO,-6.00,EUR\n16/03/2026,CAFE,-3.00,USD\n")
        val result = state.result!!
        val known = result.settled.missing.size + result.unreadableCount
        assertWithMessage("checked ${result.isChecked}, message ${state.message}, accounts ${state.accounts}").that(known).isEqualTo(3)
    }

    @Test
    fun `a line from the future does not check the time until then`() = runBlocking<Unit> {
        val state = open().read("Date,Description,Amount\n2026-03-14,SHOP,-12.50\n2029-03-15,INSTALMENT,-6.00\n")
        assertThat(state.result!!.checkedDay!!).isAtMost(LocalDays.number(System.currentTimeMillis()))
    }

    @Test
    fun `a date that was skipped elsewhere while the page is open`() = runBlocking<Unit> {
        room.recurring.insert(rule("rent", "600.00", day = 16, asksFirst = true))
        val viewModel = open()
        viewModel.read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-14,FLAT 4,-600.00\n")
        viewModel.sayYes("FLAT 4")
        assertThat(statements.answerBill.skip("rent", 0, at(16)).getOrThrow()).isTrue()
        delay(500)
        viewModel.save()
        viewModel.waitFor { it.work == null }
        // April must still be open
        assertThat(room.recurring.getById("rent")!!.nextIndex).isEqualTo(1)
    }

    @Test
    fun `stopping when all is written already`() = runBlocking<Unit> {
        val reached = CompletableDeferred<Unit>()
        val slow = object : ReadingMemory {
            override suspend fun get(walletId: String): RememberedReading? = null
            override suspend fun set(walletId: String, reading: RememberedReading) { reached.complete(Unit); delay(600) }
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
    fun `two plans of one price are told apart by their names`() = runBlocking<Unit> {
        room.recurring.insert(rule("a", "9.99", day = 14).copy(description = "Netflix"))
        room.recurring.insert(rule("b", "9.99", day = 16).copy(description = "Spotify"))
        val state = open().read("Date,Description,Amount\n2026-01-05,OLD,-10.00\n2026-03-15,SPOTIFY AB,-9.99\n")
        assertThat((state.doubtOf("SPOTIFY AB") as Doubt.Planned).payment.name).isEqualTo("Spotify")
    }

    @Test
    fun `a transfer does not move the beginning of a wallet`() = runBlocking<Unit> {
        room.addWallet("new", "1000.00")
        save(expense("first", "1.00", from = "new", time = at(17)))
        save(income("From new", "200.00", to = "cash", time = at(14)))
        val first = open(walletId = "new")
        first.read("Date,Description,Amount\n2026-03-17,FIRST,-1.00\n2026-03-18,STANDING ORDER,-200.00\n")
        first.sayYes("STANDING ORDER")
        first.saveAll()
        val next = open(walletId = "new").read("Date,Description,Amount\n2026-03-16,EARLY,-33.00\n2026-03-17,FIRST,-1.00\n2026-03-18,STANDING ORDER,-200.00\n")
        assertThat(next.added()).isEmpty()
    }

    @Test
    fun `several kinds of files are read as they are meant`() = runBlocking<Unit> {
        val all = listOf(
            entriesOf("!Option:AutoSwitch\n!Account\nNChecking\nTBank\n^\nNCard\nTCCard\n^\n!Clear:AutoSwitch\n!Account\nNChecking\nTBank\n^\n!Type:Bank\nD3/14'26\nT-1,250.00\nPSHOP\nLFood\nSFood\n$-1,000.00\nSHome\n$-250.00\n^\n" +
                "!Account\nNBroker\nTInvst\n^\n!Type:Invst\nD3/15'26\nNBuy\nT500.00\n^\n!Account\nNCard\nTCCard\n^\n!Type:CCard\nD3/16'26\nT-20.00\nPCAFE\n^\n"),
            entriesOf("<?xml version=\"1.0\"?><?OFX OFXHEADER=\"200\"?><OFX><CCSTMTRS><CURDEF>EUR</CURDEF><CCACCTFROM><ACCTID>1111</ACCTID></CCACCTFROM><STMTTRN><DTPOSTED>20260314235959[-5:EST]</DTPOSTED><TRNAMT>-5,25</TRNAMT><NAME>A &amp; B</NAME></STMTTRN></CCSTMTRS>" +
                "<STMTRS><CURDEF>EUR</CURDEF><BANKACCTFROM><ACCTID>2222</ACCTID></BANKACCTFROM><STMTTRN><DTPOSTED>20260315</DTPOSTED><TRNAMT>7</TRNAMT><BANKACCTTO><ACCTID>9999</ACCTID></BANKACCTTO></STMTTRN><LEDGERBAL><BALAMT>70.00</BALAMT></LEDGERBAL></STMTRS></OFX>"),
            entriesOf("التاريخ;البيان;المبلغ\n١٤/٠٣/٢٠٢٦;بقالة;-١٬٢٥٠٫٥٠\n١٥/٠٣/٢٠٢٦;راتب;٥٬٠٠٠٫٠٠\n"),
            entriesOf("التاريخ;البيان;المبلغ\n14/03/2026;بقالة البيت الكبير;-1250.50\n15/03/2026;راتب الشهر من العمل;5000.00\n", java.nio.charset.Charset.forName("windows-1256")),
            entriesOf("दिनांक,विवरण,राशि\n१४/०३/२०२६,दुकान,\"-१,२५,०००.५०\"\n"),
            entriesOf("Date,Details,Money Out,Money In,Balance\n03/14/2026,A,1.500,,98.500\n03/15/2026,B,,2.250,100.750\n03/16/2026,C,10.000,,90.750\n"),
            entriesOf("Date,Description,Amount,Balance\n16/03/2026,C,-1.00,97.00\n14/03/2026,A,-1.00,99.00\n15/03/2026,B,-1.00,98.00\n")
        )
        assertThat(all.joinToString("\n")).isEqualTo("")
    }
}
