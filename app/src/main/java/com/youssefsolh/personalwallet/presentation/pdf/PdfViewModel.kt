package com.youssefsolh.personalwallet.presentation.pdf

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.pdf.PdfReportMaker
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.pdf.PdfChoice
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.exporting.ExportStep
import com.youssefsolh.personalwallet.presentation.exporting.FileForUser
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class PdfUiState(
    val step: ExportStep = ExportStep.CHOICE,
    val period: ReportPeriod = ReportPeriod.MONTH,
    /** The days of the report, or null until they are known. */
    val range: ReportBuckets.Range? = null,
    /** Whether a later week, month or year has already started. */
    val canGoForward: Boolean = false,
    /** What there is to choose from: the everyday wallets, then the savings goals. */
    val wallets: List<Wallet> = emptyList(),
    /** Null for all of them. */
    val chosenWalletIds: Set<String>? = null,
    val withTransactions: Boolean = false,
    /** What is to stand at the top. */
    val title: String = "",
    /** From 0 to 1, while the file is made. */
    val progress: Float = 0f,
    val file: ReadyPdf? = null,
    /** A copy of the file is on its way to the place the user has chosen. */
    val isSaving: Boolean = false,
    val message: UiText? = null
) {
    val chosenWallets: List<Wallet>? get() = chosenWalletIds?.let { ids -> wallets.filter { it.id in ids } }
}

/** A report that waits to be saved or sent. */
data class ReadyPdf(
    val name: String,
    /** In bytes. */
    val size: Long,
    val pageCount: Int
)

/** Asks what the report is about, has it made, and hands it over. */
@HiltViewModel
class PdfViewModel @Inject constructor(
    private val maker: PdfReportMaker,
    folder: ExportFolder,
    private val walletRepository: WalletRepository,
    private val getPeriods: GetPeriodsUseCase,
    afterClosing: AfterClosing,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfUiState())
    val uiState: StateFlow<PdfUiState> = _uiState.asStateFlow()

    /** What the user has said. It is kept when Android closes the app in the background. */
    @Serializable
    private data class Task(
        val period: ReportPeriod = ReportPeriod.MONTH,
        val start: Long? = null,
        val end: Long? = null,
        val walletIds: Set<String>? = null,
        val withTransactions: Boolean = false,
        val title: String = "",
        /** Of the file that was made. */
        val pageCount: Int = 0
    ) {
        val range: ReportBuckets.Range? get() = if (start != null && end != null) ReportBuckets.Range(start, end) else null
    }

    private var task = Task()
        set(value) {
            field = value
            savedState[TASK] = Json.encodeToString(Task.serializer(), value)
            _uiState.update {
                it.copy(
                    period = value.period,
                    range = value.range,
                    canGoForward = value.period.unit != null && value.end != null && value.end < System.currentTimeMillis(),
                    chosenWalletIds = value.walletIds,
                    withTransactions = value.withTransactions,
                    title = value.title
                )
            }
        }

    private var writing: Job? = null
    private val file = FileForUser(folder, afterClosing, savedState)

    /** Two quick taps on an arrow are two steps: the second one waits for the first. */
    private val oneStepAtATime = Mutex()

    init {
        savedState.get<String>(TASK)?.let { text ->
            runCatching { Json.decodeFromString(Task.serializer(), text) }.onSuccess { task = it }
        }
        if (file.wasMade) showFile()
        viewModelScope.launch {
            walletRepository.getAllWallets().catch { Log.w(TAG, "Reading the wallets failed", it) }.collect { wallets ->
                val all = wallets.everyday() + wallets.filter { it.isGoal }
                _uiState.update { it.copy(wallets = all) }
            }
        }
    }

    /** The screen is in front. [asked] is the period it was opened for, which counts until the user chooses another one. */
    fun onShown(asked: PdfRoute) {
        file.onShown()
        if (task.range != null) return
        val period = ReportPeriod.entries.firstOrNull { it.name == asked.period } ?: ReportPeriod.MONTH
        if (asked.start != null && asked.end != null) {
            task = task.copy(period = period, start = asked.start, end = asked.end)
        } else {
            onPeriodSelected(period.takeIf { it.unit != null } ?: ReportPeriod.MONTH)
        }
    }

    // What the report is about

    /** This week, month or year. Free dates come with their days, in [onDatesSelected]. */
    fun onPeriodSelected(period: ReportPeriod) {
        val unit = period.unit ?: return
        step(period) { _, periods -> periods.containing(System.currentTimeMillis(), unit) }
    }

    /** Both as the calendar gives them. Without an end it is one day. */
    fun onDatesSelected(startPickerMillis: Long, endPickerMillis: Long?) =
        step(ReportPeriod.CUSTOM) { _, _ -> PickerDates.range(startPickerMillis, endPickerMillis) }

    fun onPreviousPeriod() = step { state, periods -> periodAt(state.range?.start?.minus(1), state.period, periods) }

    fun onNextPeriod() = step { state, periods ->
        periodAt(state.range?.end?.plus(1)?.takeIf { it <= System.currentTimeMillis() }, state.period, periods)
    }

    private fun periodAt(moment: Long?, period: ReportPeriod, periods: Periods): ReportBuckets.Range? =
        if (moment == null || period.unit == null) null else periods.containing(moment, period.unit)

    private fun step(period: ReportPeriod? = null, to: (PdfUiState, Periods) -> ReportBuckets.Range?) {
        viewModelScope.launch {
            oneStepAtATime.withLock {
                val range = to(_uiState.value, getPeriods()) ?: return@withLock
                task = task.copy(period = period ?: task.period, start = range.start, end = range.end)
            }
        }
    }

    /** Null for all of them, also those that will come. */
    fun chooseWallets(ids: Set<String>?) {
        task = task.copy(walletIds = ids?.takeUnless { chosen -> _uiState.value.wallets.all { it.id in chosen } })
    }

    fun chooseTransactions(withTransactions: Boolean) {
        task = task.copy(withTransactions = withTransactions)
    }

    fun onTitleChanged(title: String) {
        task = task.copy(title = title.cutTo(MOST_OF_TITLE))
    }

    // The file

    fun create() {
        val state = _uiState.value
        val range = state.range
        if (state.step == ExportStep.WRITING || range == null) return
        val choice = PdfChoice(range, state.period.unit, state.chosenWalletIds, state.withTransactions, state.title.trim())
        _uiState.update { it.copy(step = ExportStep.WRITING, progress = 0f, message = null) }
        writing = viewModelScope.launch {
            maker.make(choice) { step -> _uiState.update { it.copy(progress = step) } }.fold(
                onSuccess = { made ->
                    file.keep(made.file)
                    task = task.copy(pageCount = made.pageCount)
                    showFile()
                },
                onFailure = { e ->
                    Log.w(TAG, "Making the report failed", e)
                    _uiState.update { it.copy(step = ExportStep.CHOICE, message = e.toUiText(R.string.pdf_failed)) }
                }
            )
        }
    }

    /** Nothing is left of the file then. */
    fun stop() {
        writing?.cancel()
        _uiState.update { if (it.step == ExportStep.WRITING) it.copy(step = ExportStep.CHOICE) else it }
    }

    private fun showFile() {
        val made = findFile() ?: return
        _uiState.update { it.copy(step = ExportStep.READY, file = ReadyPdf(made.name, made.length(), task.pageCount)) }
    }

    /** Null when it is gone, and then the user is told. */
    private fun findFile() = file.find().also { if (it == null) tellGone() }

    private fun tellGone() =
        _uiState.update { it.copy(step = ExportStep.CHOICE, file = null, isSaving = false, message = uiText(R.string.export_gone)) }

    /** What to call the copy, or null when there is nothing to save any more. */
    fun nameForSaving(): String? = findFile()?.name

    /** Puts a copy in the [place] that the user has chosen. It gets there even if the screen is closed meanwhile. */
    fun save(place: Uri) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, message = null) }
        val isUnderWay = file.save(place) { message -> _uiState.update { it.copy(isSaving = false, message = message) } }
        if (!isUnderWay) tellGone()
    }

    /** Returns the address under which another app can read the file, or null when it is gone. */
    fun send(): Uri? = file.send().also { if (it == null) tellGone() }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    override fun onCleared() = file.onCleared()

    private companion object {
        const val TAG = "PdfViewModel"
        const val TASK = "pdf"

        /** Three lines of the paper hold about as much. */
        const val MOST_OF_TITLE = 100
    }
}
