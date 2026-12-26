package com.youssefsolh.personalwallet.presentation.matching

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.DateOrder
import com.youssefsolh.personalwallet.domain.importing.EntryKind
import com.youssefsolh.personalwallet.domain.importing.FileContent
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.fold
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.MatchStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.ReadingMemory
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import com.youssefsolh.personalwallet.domain.matching.SaveStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.SavedStatement
import com.youssefsolh.personalwallet.domain.matching.StatementAnswers
import com.youssefsolh.personalwallet.domain.matching.UndoStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.accounts
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.importing.ColumnsUiState
import com.youssefsolh.personalwallet.presentation.importing.message
import com.youssefsolh.personalwallet.presentation.importing.toImportText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Puts a statement of the bank next to a wallet, and saves what comes of it once the user has seen it. */
@HiltViewModel
class MatchViewModel @Inject constructor(
    private val files: ImportFiles,
    private val currencyRepository: CurrencyRepository,
    private val walletRepository: WalletRepository,
    private val matchStatement: MatchStatementUseCase,
    private val saveStatement: SaveStatementUseCase,
    private val undoStatement: UndoStatementUseCase,
    private val memory: ReadingMemory,
    private val savedEntries: SavedEntries,
    private val choreSignal: ChoreSignal,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(MatchUiState())
    val uiState: StateFlow<MatchUiState> = _uiState.asStateFlow()

    /** Kept when Android closes the app in the background, for example while the user looks something up at the bank. */
    @Serializable
    private data class Task(
        val uri: String,
        val alphabet: Alphabet? = null,
        val found: FileReading? = null,
        val reading: FileReading? = null,
        /** The user, or an earlier statement of this wallet, has said that it is read rightly. */
        val isPastColumns: Boolean = false,
        val account: FileWallet? = null,
        /** That of the last statement, see [RememberedReading.account]. */
        val accountBefore: Int? = null,
        /** The app has looked whether what was spent is written without a minus. */
        val hasLookedAtSigns: Boolean = false,
        val answers: StatementAnswers = StatementAnswers()
    ) {
        val hasAnswers: Boolean get() = alphabet != null || answers != StatementAnswers()
    }

    private var walletId: String? = null
    private var task: Task? = null
        set(value) {
            field = value
            // Android refuses to keep more than a little. Nobody gives that many answers without saving in between
            val kept = value?.let { if (it.answers.lines.size > MOST_KEPT) it.copy(answers = StatementAnswers()) else it }
            savedState[TASK] = kept?.let { json.encodeToString(Task.serializer(), it) }
            _uiState.update { it.copy(hasAnswers = value?.hasAnswers == true) }
        }
    private var file: OpenedFile? = null

    private var job: Job? = null
    private var columnsJob: Job? = null

    /** Calling it again changes nothing. */
    fun start(walletId: String) {
        if (this.walletId != null) return
        this.walletId = walletId
        viewModelScope.launch {
            val wallet = walletRepository.getWalletById(walletId)
            _uiState.update { it.copy(wallet = wallet, failure = if (wallet == null) uiText(R.string.error_wallet_not_found) else it.failure) }
        }
        savedState.get<String>(TASK)?.let { text ->
            runCatching { json.decodeFromString(Task.serializer(), text) }.getOrNull()?.let(::open)
        }
        // What is changed or deleted from this page, or by a bill that is due, changes what is found
        viewModelScope.launch {
            matchStatement.changes(walletId).catch { Log.w(TAG, "Changes can't be followed", it) }.collect {
                val state = _uiState.value
                if (state.step == MatchStep.RESULT && state.work != MatchWork.SAVING && !state.isSaved) work(MatchWork.READING) { showResult() }
            }
        }
    }

    // The file

    fun openFile(uri: Uri) = open(Task(uri.toString()))

    fun onNoPicker() = _uiState.update { it.copy(message = uiText(R.string.no_app_for_choosing)) }

    private fun open(new: Task) {
        val id = walletId ?: return
        work(MatchWork.READING) {
            val picked = files.read(new.uri.toUri()).getOrThrow()
            val currencies = currencyRepository.getAllCurrencies().first()
            val wallet = walletRepository.getWalletById(id)
            val opened = calculate { onStep -> OpenedFile.open(picked.bytes, new.alphabet, currencies, System.currentTimeMillis(), onStep = onStep) }
            val found = new.found ?: calculate { opened.findReading() }.let {
                // Where the file doesn't say what the amounts are in, they are in what the wallet is in
                if (it.isCurrencyKnown || wallet == null) it else it.copy(currency = wallet.currency)
            }
            val remembered = if (new.reading == null) memory.get(id) else null
            val asBefore = remembered?.applyTo(found, opened.columnNames(found))
            file = opened
            _uiState.update { it.copy(fileName = picked.name, currencies = currencies, wallet = wallet) }
            task = new.copy(
                found = found,
                reading = new.reading ?: asBefore ?: found,
                isPastColumns = new.isPastColumns || asBefore != null,
                hasLookedAtSigns = new.hasLookedAtSigns || asBefore != null,
                accountBefore = new.accountBefore ?: remembered?.account?.takeIf { asBefore != null }
            )
            if (new.isPastColumns || asBefore != null || found.isSure) showResult() else showColumns()
        }
    }

    // The columns

    private suspend fun showColumns(hasTwoAmounts: Boolean? = null) {
        val opened = file ?: return
        val reading = task?.reading ?: return
        val sample = calculate { opened.sample(reading) }
        _uiState.update {
            it.copy(
                step = MatchStep.COLUMNS,
                columns = ColumnsUiState(
                    reading = reading,
                    sample = sample,
                    hasTwoAmounts = hasTwoAmounts ?: (ImportField.MONEY_IN in reading.columns || ImportField.MONEY_OUT in reading.columns),
                    alphabet = task?.alphabet
                )
            )
        }
    }

    private fun changeReading(hasTwoAmounts: Boolean? = null, change: (OpenedFile, FileReading) -> FileReading) {
        val opened = file ?: return
        val current = task ?: return
        val reading = current.reading ?: return
        columnsJob?.cancel()
        columnsJob = viewModelScope.launch {
            val changed = calculate { change(opened, reading) }
            // Read in another way, the lines are others, and so are the questions about them
            task = current.copy(reading = changed, isPastColumns = false, account = null, answers = StatementAnswers(bank = current.answers.bank))
            showColumns(hasTwoAmounts ?: _uiState.value.columns?.hasTwoAmounts)
        }
    }

    fun chooseColumn(field: ImportField, column: Int?) = changeReading { file, reading ->
        file.withColumns(reading, if (column == null) reading.columns - field else reading.columns + (field to column))
    }

    fun chooseTwoAmounts(two: Boolean) = changeReading(hasTwoAmounts = two) { file, reading ->
        file.withColumns(reading, if (two) reading.columns - ImportField.AMOUNT else reading.columns - ImportField.MONEY_IN - ImportField.MONEY_OUT)
    }

    fun chooseDateOrder(order: DateOrder) = changeReading { _, reading -> reading.copy(dateOrder = order) }

    fun chooseDecimalSign(sign: Char) = changeReading { _, reading -> reading.copy(decimalSign = sign) }

    fun choosePlainIsExpense(isExpense: Boolean) {
        task = task?.copy(hasLookedAtSigns = true)
        changeReading { _, reading -> reading.copy(plainIsExpense = isExpense) }
    }

    fun chooseTypeWord(word: String, kind: RowKind) {
        // The empty word stands for the amounts without a sign
        if (word.isEmpty()) task = task?.copy(hasLookedAtSigns = true)
        changeReading { _, reading -> reading.copy(typeWords = reading.typeWords + (word to kind)) }
    }

    fun chooseCurrency(code: String) = changeReading { _, reading -> reading.copy(currency = code, isCurrencyKnown = true) }

    fun chooseAlphabet(alphabet: Alphabet) {
        task?.let { open(Task(it.uri, alphabet = alphabet)) }
    }

    fun finishColumns() {
        if (_uiState.value.columns?.isComplete != true) return
        viewModelScope.launch {
            // A choice may still be on its way into the reading
            columnsJob?.join()
            if (_uiState.value.columns?.isComplete != true) return@launch
            task = task?.copy(isPastColumns = true)
            work(MatchWork.READING) { showResult() }
        }
    }

    fun changeColumns() = work(MatchWork.READING) { showColumns() }

    // The account

    fun chooseAccount(account: FileWallet) {
        task = task?.copy(account = account, answers = StatementAnswers())
        work(MatchWork.READING) { showResult() }
    }

    /** Null when the user has to say which one it is, or when there is none in the currency of the wallet. */
    private fun accountIn(accounts: Map<FileWallet, Int>, current: Task): FileWallet? {
        val wallet = _uiState.value.wallet ?: return null
        val possible = accounts.keys.filter { it.currency == wallet.currency }
        return possible.firstOrNull { it == current.account }
            ?: possible.singleOrNull()?.takeUnless { isOtherAccount(it, current) }
            ?: possible.singleOrNull { it.name.hashCode() == current.accountBefore }
            ?: possible.singleOrNull { it.name.isNotEmpty() && it.name.fold() == wallet.name.fold() }
    }

    /** The last statement of this wallet was about an account with another name. */
    private fun isOtherAccount(account: FileWallet, current: Task): Boolean =
        current.accountBefore != null && account.name.isNotEmpty() && account.name.hashCode() != current.accountBefore

    // The result

    private suspend fun showResult() {
        val opened = file ?: return
        val id = walletId ?: return
        val current = task ?: return
        val reading = current.reading ?: return
        val read = calculate { onStep -> opened.read(reading, onStep) }
        if (read.entries.isEmpty() || read.unknownTypes.isNotEmpty()) {
            showColumns()
            if (read.unknownTypes.isEmpty()) _uiState.update { it.copy(message = uiText(R.string.import_no_entries)) }
            return
        }
        val accounts = read.accounts()
        val account = accountIn(accounts, current)
        if (account == null) {
            val currency = _uiState.value.wallet?.currency
            val possible = accounts.filterKeys { it.currency == currency }
            if (possible.isEmpty()) {
                showColumns()
                val inFile = accounts.keys.map { it.currency }.distinct().take(SHOWN_CODES).joinToString(", ")
                _uiState.update { it.copy(message = uiText(R.string.match_other_currency, inFile, currency.orEmpty())) }
            } else {
                _uiState.update {
                    it.copy(step = MatchStep.ACCOUNT, accounts = possible, isOtherAccount = possible.keys.all { account -> isOtherAccount(account, current) })
                }
            }
            return
        }
        val statement = calculate { matchStatement(id, read, account) }
        if (statement == null) {
            _uiState.update { it.copy(message = uiText(R.string.error_wallet_not_found)) }
            return
        }
        if (statement.seemsReversed && !current.hasLookedAtSigns && reading.dependsOnMinus) {
            task = current.copy(reading = reading.copy(plainIsExpense = !reading.plainIsExpense), hasLookedAtSigns = true)
            showResult()
            return
        }
        // Nothing found in a file that nobody has looked at yet: probably it is read wrongly
        if (statement.match.found.isEmpty() && statement.rows.isNotEmpty() && !current.isPastColumns) {
            showColumns()
            return
        }
        // A card can have its purchases without a sign and its payments with a minus. Too little was found here to tell
        if (!current.isPastColumns && !current.hasLookedAtSigns && reading.dependsOnMinus && !reading.plainIsExpense &&
            account !in read.balances && statement.match.found.size < ENOUGH_FOUND && read.isMostlyIncome(account)
        ) {
            showColumns()
            return
        }
        // The user may have said something while it was matched again
        val latest = task ?: return
        task = latest.copy(account = account, hasLookedAtSigns = true)
        _uiState.update {
            it.copy(
                step = MatchStep.RESULT,
                wallet = statement.wallet,
                result = MatchResult(
                    statement, latest.answers, read.unreadable, read.unreadableCount,
                    otherCurrencies = accounts.filterKeys { it.name == account.name && it.currency != account.currency }.mapKeys { it.key.currency }
                )
            )
        }
    }

    private fun FileContent.isMostlyIncome(account: FileWallet): Boolean {
        val kinds = entries.filter { it.wallet == account }.map { it.kind }
        return kinds.count { it == EntryKind.INCOME } * 2 > kinds.size
    }

    private fun answer(change: (StatementAnswers) -> StatementAnswers) {
        if (_uiState.value.work == MatchWork.SAVING) return
        val current = task ?: return
        val answers = change(current.answers)
        task = current.copy(answers = answers)
        _uiState.update { it.copy(result = it.result?.copy(answers = answers)) }
    }

    fun chooseLine(line: Int, isAdded: Boolean) =
        answer { it.copy(lines = it.lines + (line to (it.lines[line] ?: LineAnswer()).copy(isAdded = isAdded))) }

    /** Whoever says what a line is wants to have it. */
    fun chooseTarget(line: Int, target: LineTarget) = answer { answers ->
        // A payment is made once, so another line that was called the same is open again
        val others = if (target is LineTarget.Planned || target is LineTarget.OtherHalf) answers.lines.filterValues { it.target != target } else answers.lines
        answers.copy(lines = others + (line to LineAnswer(isAdded = true, target = target)))
    }

    fun answerGroup(key: String, answer: GroupAnswer) = answer { it.copy(groups = it.groups + (key to answer)) }

    /** Asks all questions again. */
    fun askAgain() = answer { it.copy(groups = emptyMap()) }

    fun onBankChanged(text: String) = answer { it.copy(bank = text) }

    fun chooseChecked(isChecked: Boolean) = answer { it.copy(isChecked = isChecked) }

    // Saving

    fun save() {
        val state = _uiState.value
        val result = state.result ?: return
        if (state.work != null || state.isSaved) return
        work(MatchWork.SAVING) {
            val page = coroutineContext
            // Once it is written it is written: stopping can only come before that, between two lines
            val saved = withContext(NonCancellable) {
                saveStatement(result.statement, result.settled, result.isChecked) { step ->
                    page.ensureActive()
                    publish(step)
                }.onSuccess(::finish)
            }
            if ((saved.exceptionOrNull() as? ImportException)?.failure == ImportFailure.CHOICE_OUTDATED) {
                showResult()
                _uiState.update { it.copy(message = uiText(R.string.match_outdated)) }
                return@work
            }
            saved.getOrThrow()
        }
    }

    /** The way back is there before anything else can go wrong. */
    private fun finish(done: SavedStatement) {
        savedEntries.announce(
            if (done.addedCount == 0) uiText(R.string.match_saved) else UiText.Counted(R.plurals.match_saved_added, done.addedCount),
            Undo { undoStatement(done).onSuccess { choreSignal.onFinished() }.isSuccess }
        )
        choreSignal.onFinished()
        val finished = task
        val columnNames = finished?.reading?.let { file?.columnNames(it) }.orEmpty()
        forgetFile()
        _uiState.update { it.copy(isSaved = true) }
        if (finished != null) viewModelScope.launch(NonCancellable) { remember(done.walletId, finished, columnNames) }
    }

    private suspend fun remember(walletId: String, current: Task, columnNames: List<String>) {
        val reading = current.reading ?: return
        // Not worth a message: the next time the app asks once more
        resultOf {
            RememberedReading.of(reading, columnNames, current.account?.name?.ifEmpty { null })?.let { memory.set(walletId, it) }
        }.onFailure { Log.w(TAG, "The columns can't be remembered", it) }
    }

    // Moving on

    fun goBack() {
        val state = _uiState.value
        when {
            // The page is about to close by itself
            state.isSaved -> Unit
            state.work != null -> stop()
            state.step == MatchStep.RESULT && state.accounts.size > 1 -> _uiState.update { it.copy(step = MatchStep.ACCOUNT) }
            else -> startOver()
        }
    }

    /** Stops reading or saving. Nothing has been changed then. */
    fun stop() {
        job?.cancel()
        // What was written until then is taken back first. Or it was all written, and then the page closes
        if (_uiState.value.work == MatchWork.SAVING) return
        _uiState.update { it.copy(work = null, progress = null) }
        if (_uiState.value.step == MatchStep.START) forgetFile()
    }

    private fun startOver() {
        job?.cancel()
        columnsJob?.cancel()
        forgetFile()
        _uiState.update { MatchUiState(wallet = it.wallet) }
    }

    private fun forgetFile() {
        task = null
        file = null
    }

    fun onMessageShown() = _uiState.update { it.copy(message = null) }

    /** One thing at a time: what is still going on is stopped. */
    private fun work(kind: MatchWork, block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        columnsJob?.cancel()
        _uiState.update { it.copy(work = kind, progress = null, failure = null, message = null) }
        job = viewModelScope.launch {
            val problem = try {
                block()
                null
            } catch (e: CancellationException) {
                if (kind == MatchWork.SAVING) _uiState.update { it.copy(work = null, progress = null) }
                throw e
            } catch (e: OutOfMemoryError) {
                ImportFailure.TOO_LARGE.message()
            } catch (e: Exception) {
                Log.w(TAG, "$kind failed", e)
                e.toImportText(if (kind == MatchWork.SAVING) R.string.match_save_failed else R.string.import_read_failed)
            }
            _uiState.update {
                val isFirst = it.step == MatchStep.START
                it.copy(
                    work = null,
                    progress = null,
                    failure = problem.takeIf { isFirst },
                    message = if (problem != null && !isFirst) problem else it.message
                )
            }
        }
    }

    private suspend fun <R> calculate(block: suspend (onStep: (Float) -> Unit) -> R): R = withContext(Dispatchers.Default) {
        block { step ->
            ensureActive()
            publish(step)
        }
    }

    private fun publish(step: Float) = _uiState.update { it.copy(progress = step) }

    private companion object {
        /** So many transactions that were found show that the signs are right. */
        const val ENOUGH_FOUND = 3
        const val TAG = "MatchViewModel"
        const val TASK = "statement"
        const val MOST_KEPT = 500
        const val SHOWN_CODES = 3
        val json = Json { allowStructuredMapKeys = true }
    }
}
