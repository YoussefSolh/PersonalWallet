package com.youssefsolh.personalwallet.presentation.exporting

import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.exporting.ExportedFile
import com.youssefsolh.personalwallet.data.exporting.TablesExporter
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.range
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject

/**
 * Asks what goes into the file with everything, has it written, and hands it over. The file waits in
 * the app's private folder until then, and goes when the screen is closed. Only one that was sent
 * stays for a day, because the other app may still be reading it.
 */
@HiltViewModel
class ExportViewModel @Inject constructor(
    private val exporter: TablesExporter,
    private val folder: ExportFolder,
    private val walletRepository: WalletRepository,
    private val attachmentRepository: AttachmentRepository,
    private val getPeriods: GetPeriodsUseCase,
    private val afterClosing: AfterClosing,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExportUiState())
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()

    /**
     * What the user has said, and the file that came of it. It is kept when Android closes the app in
     * the background: while a place for the file is chosen, another app is in front.
     */
    @Serializable
    private data class Task(
        val period: ExportPeriod = ExportPeriod.ALL,
        val start: Long? = null,
        val end: Long? = null,
        val walletIds: Set<String>? = null,
        val withPhotos: Boolean = false,
        val file: Written? = null
    ) {
        val ownDates: ReportBuckets.Range? get() = if (start != null && end != null) ReportBuckets.Range(start, end) else null
    }

    @Serializable
    private data class Written(val path: String, val transactionCount: Int, val missingPhotoCount: Int, val wasSent: Boolean = false)

    private var task = Task()
        set(value) {
            field = value
            savedState[TASK] = Json.encodeToString(Task.serializer(), value)
            _uiState.update {
                val own = value.ownDates
                it.copy(
                    period = value.period,
                    ranges = if (own == null) it.ranges else it.ranges + (ExportPeriod.OWN_DATES to own),
                    chosenWalletIds = value.walletIds,
                    withPhotos = value.withPhotos
                )
            }
        }

    private var writing: Job? = null
    private var saving: Job? = null
    private var isClosed = false

    /**
     * Android asks for the state of a screen when the app goes to the background. From then on it can
     * close the screen and bring it back later, and only [onShown] tells that it did not.
     */
    private var mayComeBack = false

    init {
        savedState.get<String>(TASK)?.let { text ->
            runCatching { Json.decodeFromString(Task.serializer(), text) }.onSuccess { task = it }
        }
        if (task.file != null) showFile()
        savedState.setSavedStateProvider(BACKGROUND) {
            mayComeBack = true
            Bundle.EMPTY
        }
        viewModelScope.launch {
            walletRepository.getAllWallets().catch { Log.w(TAG, "Reading the wallets failed", it) }.collect { wallets ->
                val all = wallets.everyday() + wallets.filter { it.isGoal }
                _uiState.update { it.copy(wallets = all) }
            }
        }
        viewModelScope.launch {
            attachmentRepository.observeRecordsWithPhotos().catch { Log.w(TAG, "Looking for photos failed", it) }
                .collect { records -> _uiState.update { it.copy(hasPhotos = records.isNotEmpty()) } }
        }
    }

    /** The screen is in front, perhaps on another day than before. */
    fun onShown() {
        mayComeBack = false
        viewModelScope.launch {
            val periods = getPeriods()
            val now = System.currentTimeMillis()
            val known = ExportPeriod.entries.mapNotNull { period -> period.range(periods, now)?.let { period to it } }
            _uiState.update { it.copy(ranges = it.ranges + known) }
        }
    }

    // What goes into the file

    /** The user's own dates have to be picked first, see [chooseDates]. */
    fun choosePeriod(period: ExportPeriod) {
        if (period == ExportPeriod.OWN_DATES && task.ownDates == null) return
        task = task.copy(period = period)
    }

    /** Both as the calendar gives them. Without an end it is one day. */
    fun chooseDates(startPickerMillis: Long, endPickerMillis: Long?) {
        val days = PickerDates.range(startPickerMillis, endPickerMillis)
        task = task.copy(period = ExportPeriod.OWN_DATES, start = days.start, end = days.end)
    }

    /** Null for all of them, also those that will come. */
    fun chooseWallets(ids: Set<String>?) {
        task = task.copy(walletIds = ids?.takeUnless { chosen -> _uiState.value.wallets.all { it.id in chosen } })
    }

    fun choosePhotos(withPhotos: Boolean) {
        task = task.copy(withPhotos = withPhotos)
    }

    // The file

    fun create() {
        val state = _uiState.value
        if (state.step == ExportStep.WRITING) return
        val range = state.ranges[state.period]
        // A moment too early. Without its days the file would have all transactions
        if (range == null && state.period != ExportPeriod.ALL) return
        val choice = ExportChoice(range, state.chosenWalletIds, withPhotos = state.withPhotos && state.hasPhotos)
        _uiState.update { it.copy(step = ExportStep.WRITING, progress = 0f, message = null) }
        writing = viewModelScope.launch {
            exporter.export(choice) { step -> _uiState.update { it.copy(progress = step) } }.fold(
                onSuccess = ::keep,
                onFailure = { e ->
                    Log.w(TAG, "Writing the tables failed", e)
                    _uiState.update { it.copy(step = ExportStep.CHOICE, message = e.toUiText(R.string.export_failed)) }
                }
            )
        }
    }

    private fun keep(exported: ExportedFile) {
        val summary = exported.summary
        task = task.copy(
            file = Written(folder.pathOf(exported.file), summary.rows[ExportTable.TRANSACTIONS] ?: 0, summary.missingPhotoCount)
        )
        showFile()
    }

    /** Nothing is left of the file then. */
    fun stop() {
        writing?.cancel()
        _uiState.update { if (it.step == ExportStep.WRITING) it.copy(step = ExportStep.CHOICE) else it }
    }

    private fun showFile() {
        val file = findFile() ?: return
        val written = task.file ?: return
        _uiState.update {
            it.copy(step = ExportStep.READY, file = ReadyFile(file.name, file.length(), written.transactionCount, written.missingPhotoCount))
        }
    }

    /** Null when it is gone, and then the user is told: it waits for a day, and the phone can clear it away when it needs room. */
    private fun findFile(): File? {
        val file = task.file?.let { folder.find(it.path) }
        if (file == null) {
            task = task.copy(file = null)
            _uiState.update { it.copy(step = ExportStep.CHOICE, file = null, message = uiText(R.string.export_gone)) }
        }
        return file
    }

    /** What to call the copy, or null when there is nothing to save any more. */
    fun nameForSaving(): String? = findFile()?.name

    /** Puts a copy in the [place] that the user has chosen. It gets there even if the screen is closed meanwhile. */
    fun save(place: Uri) {
        if (_uiState.value.isSaving) return
        val file = findFile()
        if (file == null) {
            afterClosing.scope.launch { folder.discard(place) }
            return
        }
        _uiState.update { it.copy(isSaving = true, message = null) }
        saving = afterClosing.scope.launch {
            folder.copyTo(place, file).fold(
                onSuccess = { finishSaving(uiText(R.string.export_saved)) },
                onFailure = { e ->
                    Log.w(TAG, "Saving the file failed", e)
                    finishSaving(e.toUiText(R.string.export_save_failed))
                }
            )
        }
    }

    private fun finishSaving(message: UiText) {
        if (isClosed) afterClosing.tell(message) else _uiState.update { it.copy(isSaving = false, message = message) }
    }

    /** Returns the address under which another app can read the file, or null when it is gone. */
    fun send(): Uri? {
        val file = findFile() ?: return null
        task = task.copy(file = task.file?.copy(wasSent = true))
        return folder.addressOf(file)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    override fun onCleared() {
        isClosed = true
        val written = task.file ?: return
        if (written.wasSent || mayComeBack) return
        afterClosing.scope.launch {
            saving?.join()
            folder.find(written.path)?.let { folder.delete(it) }
        }
    }

    private companion object {
        const val TAG = "ExportViewModel"
        const val TASK = "export"
        const val BACKGROUND = "background"
    }
}
