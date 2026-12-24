package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsRow

/** The row in Settings that leads to the page, also for someone who has sent the card away from Home. */
@Composable
fun LeftSetting(onOpen: () -> Unit, viewModel: LeftViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LeftSettingRow(state, onOpen)
}

@Composable
fun LeftSettingRow(state: LeftUiState, onOpen: () -> Unit) {
    val overview = state.overview
    SettingsRow(
        title = stringResource(R.string.left_title),
        subtitle = when {
            overview == null -> ""
            overview.left == null -> stringResource(R.string.left_pay_day_choose)
            else -> stringResource(R.string.left_setting, dayText(overview.left.payDay.day, overview.today))
        },
        onClick = onOpen
    )
}
