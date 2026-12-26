package com.youssefsolh.personalwallet.presentation.year

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.StatementPictures
import com.youssefsolh.personalwallet.domain.usecase.GetYearReviewUseCase
import com.youssefsolh.personalwallet.domain.usecase.YearReview
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The look back at a year, and the picture of it. */
@HiltViewModel
class YearViewModel @Inject constructor(
    private val getReview: GetYearReviewUseCase,
    private val pictures: StatementPictures,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(YearUiState(withAmounts = savedState[WITH_AMOUNTS] ?: true))
    val uiState: StateFlow<YearUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private var job: Job? = null

    /** Reads the year that [moment] is in. The screen calls it each time it comes to the front, because entries may have changed. */
    fun load(moment: Long) {
        job?.cancel()
        job = viewModelScope.launch {
            val time = now()
            getReview(moment, time).fold(
                onSuccess = { review -> _uiState.update { it.copy(review = review, now = time, isLoading = false, loadError = null) } },
                onFailure = { error ->
                    Log.w(TAG, "Looking back at a year failed", error)
                    _uiState.update { it.copy(isLoading = false, loadError = error.toUiText(R.string.reports_load_failed)) }
                }
            )
        }
    }

    fun onWithAmountsChanged(withAmounts: Boolean) {
        savedState[WITH_AMOUNTS] = withAmounts
        _uiState.update { it.copy(withAmounts = withAmounts) }
    }

    /** Puts a picture where the app that is chosen next can read it. [paint] draws it, away from the main thread. */
    fun share(paint: suspend () -> Bitmap?) {
        if (_uiState.value.isPreparing) return
        _uiState.update { it.copy(isPreparing = true) }
        viewModelScope.launch {
            val address = paint()?.let { picture -> pictures.save(picture).onFailure { Log.w(TAG, "Writing the picture failed", it) }.getOrNull() }
            _uiState.update {
                it.copy(isPreparing = false, readyPicture = address, message = if (address == null) uiText(R.string.statement_picture_failed) else null)
            }
        }
    }

    /** The share sheet is open. */
    fun onPictureShared() = _uiState.update { it.copy(readyPicture = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val TAG = "YearViewModel"
        const val WITH_AMOUNTS = "with_amounts"
    }
}

data class YearUiState(
    /** Null when nothing was noted in that year. */
    val review: YearReview? = null,
    val now: Long = 0L,
    /** Whether amounts are shown, and with that also in the picture. */
    val withAmounts: Boolean = true,
    val isLoading: Boolean = true,
    val loadError: UiText? = null,
    val isPreparing: Boolean = false,
    /** The address of a picture that is ready to be sent. */
    val readyPicture: Uri? = null,
    val message: UiText? = null
)
