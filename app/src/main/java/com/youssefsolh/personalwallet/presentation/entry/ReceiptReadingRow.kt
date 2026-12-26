package com.youssefsolh.personalwallet.presentation.entry

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsSwitchRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReceiptReadingViewModel @Inject constructor(private val setting: ReceiptReading) : ViewModel() {

    /** Null until it has been read. */
    val isOn: StateFlow<Boolean?> = setting.isOn.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)

    /** When it can't be stored the switch stays as it was, which says enough. */
    fun setOn(isOn: Boolean) {
        viewModelScope.launch { resultOf { setting.setOn(isOn) }.onFailure { Log.w(TAG, "Storing the setting failed", it) } }
    }

    private companion object {
        const val TAG = "ReceiptReadingViewModel"
        const val STOP_AFTER_MS = 5_000L
    }
}

/** The switch in Settings for looking at photos of receipts. */
@Composable
fun ReceiptReadingRow(viewModel: ReceiptReadingViewModel = hiltViewModel()) {
    val isOn by viewModel.isOn.collectAsStateWithLifecycle()
    ReceiptReadingRow(isOn, viewModel::setOn)
}

@Composable
internal fun ReceiptReadingRow(isOn: Boolean?, onChange: (Boolean) -> Unit) = SettingsSwitchRow(
    title = stringResource(R.string.receipt_reading_title),
    subtitle = stringResource(R.string.receipt_reading_hint),
    checked = isOn == true,
    enabled = isOn != null,
    onCheckedChange = onChange
)
