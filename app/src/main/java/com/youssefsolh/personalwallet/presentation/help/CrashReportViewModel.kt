package com.youssefsolh.personalwallet.presentation.help

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Shows the notes about crashes. Looking at them counts as having been told about them. */
@HiltViewModel
class CrashReportViewModel(
    private val notes: CrashNotes,
    private val exits: LastExits,
    private val io: CoroutineDispatcher
) : ViewModel() {

    @Inject
    constructor(notes: CrashNotes, exits: LastExits) : this(notes, exits, Dispatchers.IO)

    private val _uiState = MutableStateFlow(CrashReportUiState())
    val uiState: StateFlow<CrashReportUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val report = withContext(io) {
                resultOf { exits.look() }.onFailure { Log.w(TAG, "Asking why the app ended failed", it) }
                resultOf { notes.report().also { notes.markSeen() } }
                    .onFailure { Log.w(TAG, "Reading the report failed", it) }
                    .getOrDefault("")
            }
            _uiState.update { it.copy(isLoading = false, report = report) }
        }
    }

    fun delete() {
        viewModelScope.launch {
            withContext(io) { resultOf { notes.deleteAll() }.onFailure { Log.w(TAG, "Deleting the report failed", it) } }
            _uiState.update { it.copy(report = "", isDeleted = true) }
        }
    }

    private companion object {
        const val TAG = "CrashReportViewModel"
    }
}

data class CrashReportUiState(
    val isLoading: Boolean = true,
    /** The whole text as it is sent, or empty when there is nothing to report. */
    val report: String = "",
    /** The user has deleted the report, and the screen should close. */
    val isDeleted: Boolean = false
)
