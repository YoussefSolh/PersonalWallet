package com.youssefsolh.personalwallet.presentation.importing

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.importing.CategoryChoice
import com.youssefsolh.personalwallet.domain.importing.CategoryUse
import com.youssefsolh.personalwallet.domain.importing.DateOrder
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.GetImportSurroundingsUseCase
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.SaveImportUseCase
import com.youssefsolh.personalwallet.domain.importing.UndoImportUseCase
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Brings in transactions from a file, step by step, and undoes the last import. */
@HiltViewModel
class ImportViewModel @Inject constructor(
    private val files: ImportFiles,
    private val currencyRepository: CurrencyRepository,
    private val getSurroundings: GetImportSurroundingsUseCase,
    private val saveImport: SaveImportUseCase,
    private val undoImport: UndoImportUseCase,
    private val categoryNames: BuiltInCategoryNames,
    private val choreSignal: ChoreSignal,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    /**
     * The file and everything the user has said about it. It is kept when Android closes the app
     * in the background, for example while the user looks up a balance in the other app.
     */
    @Serializable
    private data class Task(
        val uri: String,
        val alphabet: Alphabet? = null,
        /** How the app reads the file by itself, and what the user has made of that. */
        val found: FileReading? = null,
        val reading: FileReading? = null,
        val choices: ImportChoices = ImportChoices(),
        val isPastColumns: Boolean = false
    ) {
        val hasAnswers: Boolean get() = alphabet != null || reading != found || choices != ImportChoices()
    }

    private var task: Task? = null
        set(value) {
            field = value
            savedState[TASK] = value?.let { json.encodeToString(Task.serializer(), it) }
            _uiState.update { it.copy(hasAnswers = value?.hasAnswers == true) }
        }
    private var file: OpenedFile? = null
    private var planner: ImportPlanner? = null

    private var job: Job? = null
    private var planJob: Job? = null

    init {
        viewModelScope.launch { findLastImport() }
        savedState.get<String>(TASK)?.let { text ->
            val kept = runCatching { json.decodeFromString(Task.serializer(), text) }.getOrNull() ?: return@let
            open(kept)
        }
    }

    private suspend fun findLastImport() {
        val last = try {
            undoImport.find()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Looking for the last import failed", e)
            null
        }
        _uiState.update { it.copy(lastImport = last) }
    }

    // The file

    fun openFile(uri: Uri) = open(Task(uri.toString()))

    /** No app on this phone can show the screen for choosing a file. */
    fun onNoPicker() = _uiState.update { it.copy(message = uiText(R.string.no_app_for_choosing)) }

    private fun open(new: Task) {
        work(ImportWork.READING, R.string.import_read_failed) {
            val picked = files.read(new.uri.toUri()).getOrThrow()
            val currencies = currencyRepository.getAllCurrencies().first()
            val opened = calculate { onStep -> OpenedFile.open(picked.bytes, new.alphabet, currencies, System.currentTimeMillis(), onStep = onStep) }
            val reading = new.reading ?: calculate { opened.findReading() }
            file = opened
            task = new.copy(found = new.found ?: reading, reading = reading)
            _uiState.update { it.copy(fileName = picked.name, currencies = currencies) }
            // A file of a known app needs no questions, unless something in it can mean two things
            if (new.isPastColumns || (new.reading == null && reading.app != null && reading.isSure)) showPreview() else showColumns()
        }
    }

    // The columns

    private suspend fun showColumns(hasTwoAmounts: Boolean? = null) {
        val opened = file ?: return
        val reading = task?.reading ?: return
        val sample = calculate { opened.sample(reading) }
        _uiState.update {
            it.copy(
                step = ImportStep.COLUMNS,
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
        planJob?.cancel()
        planJob = viewModelScope.launch {
            val changed = calculate { change(opened, reading) }
            task = current.copy(reading = changed, isPastColumns = false)
            showColumns(hasTwoAmounts ?: _uiState.value.columns?.hasTwoAmounts)
        }
    }

    /** [column] is null when the file does not have it. */
    fun chooseColumn(field: ImportField, column: Int?) = changeReading { file, reading ->
        file.withColumns(reading, if (column == null) reading.columns - field else reading.columns + (field to column))
    }

    /** One column for all amounts, or one for what came in and one for what went out. */
    fun chooseTwoAmounts(two: Boolean) = changeReading(hasTwoAmounts = two) { file, reading ->
        val columns = reading.columns
        file.withColumns(
            reading,
            if (two) {
                columns - ImportField.AMOUNT
            } else {
                columns - ImportField.MONEY_IN - ImportField.MONEY_OUT
            }
        )
    }

    fun chooseDateOrder(order: DateOrder) = changeReading { _, reading -> reading.copy(dateOrder = order) }

    fun chooseDecimalSign(sign: Char) = changeReading { _, reading -> reading.copy(decimalSign = sign) }

    fun choosePlainIsExpense(isExpense: Boolean) = changeReading { _, reading -> reading.copy(plainIsExpense = isExpense) }

    fun chooseTypeWord(word: String, kind: RowKind) = changeReading { _, reading -> reading.copy(typeWords = reading.typeWords + (word to kind)) }

    fun chooseCurrency(code: String) = changeReading { _, reading -> reading.copy(currency = code, isCurrencyKnown = true) }

    /** The file is read from the start again, because other letters can mean other columns. */
    fun chooseAlphabet(alphabet: Alphabet) {
        val current = task ?: return
        open(Task(current.uri, alphabet = alphabet))
    }

    fun finishColumns() {
        if (_uiState.value.columns?.isComplete == true) work(ImportWork.READING, R.string.import_read_failed) { showPreview() }
    }

    /** From the preview back to the columns. */
    fun changeColumns() = work(ImportWork.READING, R.string.import_read_failed) { showColumns() }

    // The preview

    private suspend fun showPreview() {
        val opened = file ?: return
        val current = task ?: return
        val reading = current.reading ?: return
        val content = calculate { onStep -> opened.read(reading, onStep) }
        if (content.entries.isEmpty() || content.unknownTypes.isNotEmpty()) {
            showColumns()
            if (content.unknownTypes.isEmpty()) _uiState.update { it.copy(message = uiText(R.string.import_no_entries)) }
            return
        }
        val surroundings = getSurroundings(content)
        val name = _uiState.value.fileName
        val (prepared, plan) = try {
            calculate {
                val new = ImportPlanner(content, reading, surroundings, categoryNames.get(), name, System.currentTimeMillis())
                new to new.plan(current.choices)
            }
        } catch (e: ImportException) {
            // One of the columns holds something else than the user or the app thought
            showColumns()
            _uiState.update { it.copy(message = e.failure.message()) }
            return
        }
        planner = prepared
        task = current.copy(isPastColumns = true)
        _uiState.update {
            it.copy(
                step = ImportStep.PREVIEW,
                preview = PreviewUiState(
                    plan = plan,
                    app = reading.app,
                    categories = prepared.selectableCategories,
                    unreadable = content.unreadable,
                    unreadableCount = content.unreadableCount,
                    withDuplicates = current.choices.withDuplicates,
                    withFuture = current.choices.withFuture
                )
            )
        }
    }

    private fun choose(change: (ImportChoices) -> ImportChoices) {
        val current = task ?: return
        val prepared = planner ?: return
        val choices = change(current.choices)
        task = current.copy(choices = choices)
        planJob?.cancel()
        planJob = viewModelScope.launch {
            val plan = calculate { prepared.plan(choices) }
            _uiState.update { state ->
                state.copy(
                    preview = state.preview?.copy(plan = plan, withDuplicates = choices.withDuplicates, withFuture = choices.withFuture)
                )
            }
        }
    }

    fun chooseWallet(wallet: FileWallet, choice: WalletChoice) = choose { it.copy(wallets = it.wallets + (wallet to choice)) }

    /** What it would mean if a wallet of the file was this one, for the user who is still thinking about it. */
    suspend fun tryWallet(file: FileWallet, wallet: Wallet): WalletPlan? {
        val choices = task?.choices ?: return null
        val prepared = planner ?: return null
        return calculate { prepared.plan(choices.copy(wallets = choices.wallets + (file to WalletChoice.Existing(wallet.id)))) }
            .wallets.first { it.file == file }
    }

    fun chooseCategory(category: CategoryUse, choice: CategoryChoice) = choose { it.copy(categories = it.categories + (category to choice)) }

    fun chooseDuplicates(add: Boolean) = choose { it.copy(withDuplicates = add) }

    fun chooseFuture(add: Boolean) = choose { it.copy(withFuture = add) }

    fun showCategories() = _uiState.update { it.copy(step = ImportStep.CATEGORIES) }

    // Adding and undoing

    fun save() {
        val state = _uiState.value
        val preview = state.preview ?: return
        // A choice may still be on its way into the plan
        if (state.work != null || planJob?.isActive == true || !preview.plan.isReady) return
        work(ImportWork.SAVING, R.string.import_save_failed) {
            val saved = saveImport(preview.plan, preview.app, ::publish)
            if ((saved.exceptionOrNull() as? ImportException)?.failure == ImportFailure.CHOICE_OUTDATED) {
                showPreview()
                _uiState.update { it.copy(message = ImportFailure.CHOICE_OUTDATED.message()) }
                return@work
            }
            val import = saved.getOrThrow()
            forgetFile()
            choreSignal.onFinished()
            _uiState.update { it.copy(step = ImportStep.DONE, addedCount = import.count, lacksDebts = preview.plan.sharedCount > 0) }
            findLastImport()
        }
    }

    fun undoLastImport() {
        val import = _uiState.value.lastImport?.import ?: return
        if (_uiState.value.work != null) return
        work(ImportWork.UNDOING, R.string.import_undo_failed) {
            val undone = undoImport(import.id)
            findLastImport()
            val result = undone.getOrThrow()
            choreSignal.onFinished()
            _uiState.update {
                it.copy(
                    step = ImportStep.START,
                    message = if (result.stayingWallets.isEmpty()) {
                        uiText(R.string.import_undone)
                    } else {
                        uiText(R.string.import_undone_staying, result.stayingWallets.joinToString(", "))
                    }
                )
            }
        }
    }

    // Moving on

    /** Stops reading or adding. Nothing has been added then. */
    fun stop() {
        job?.cancel()
        _uiState.update { it.copy(work = null, progress = null) }
        if (_uiState.value.step == ImportStep.START) forgetFile()
    }

    /** One step back. On the first and the last step that is out of the screen, which is not up to this class. */
    fun goBack() {
        val state = _uiState.value
        when {
            // That takes a moment only, and it is too late to change one's mind
            state.work == ImportWork.UNDOING -> Unit
            state.work != null -> stop()
            state.step == ImportStep.CATEGORIES -> _uiState.update { it.copy(step = ImportStep.PREVIEW) }
            // A known app was never asked about its columns
            state.step == ImportStep.PREVIEW && state.preview?.app == null -> changeColumns()
            else -> startOver()
        }
    }

    /** For another file. */
    fun startOver() {
        job?.cancel()
        planJob?.cancel()
        forgetFile()
        _uiState.update { ImportUiState(lastImport = it.lastImport) }
    }

    private fun forgetFile() {
        task = null
        file = null
        planner = null
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    // How work is done

    /** One thing at a time: what is still going on is stopped. */
    private fun work(kind: ImportWork, failure: Int, block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        planJob?.cancel()
        _uiState.update { it.copy(work = kind, progress = null, failure = null, message = null) }
        job = viewModelScope.launch {
            val problem = try {
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                ImportFailure.TOO_LARGE.message()
            } catch (e: Exception) {
                Log.w(TAG, "$kind failed", e)
                e.toImportText(failure)
            }
            _uiState.update {
                // On the first step there is room to say more than a snackbar can
                val isFirst = it.step == ImportStep.START && kind == ImportWork.READING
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
        const val TAG = "ImportViewModel"
        const val TASK = "import"

        // Wallets and categories of the file are keys of maps
        val json = Json { allowStructuredMapKeys = true }
    }
}
