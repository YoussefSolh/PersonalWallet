package com.youssefsolh.personalwallet.presentation.ui.icons

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.screen.ChoiceDialog
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsRow
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class IconStyleViewModel @Inject constructor(private val lookSettings: LookSettings) : ViewModel() {

    fun setDrawnIcons(drawn: Boolean) {
        // Where it can't be saved everything stays as it was
        viewModelScope.launch {
            resultOf { lookSettings.setDrawnIcons(drawn) }.onFailure { Log.w("IconStyle", "Saving a setting failed", it) }
        }
    }
}

/** The setting for drawn icons or emoji. The theme already knows which it is. */
@Composable
fun IconStyleRow() {
    val viewModel: IconStyleViewModel = hiltViewModel()
    IconStyleRow(isDrawn = LocalDrawnIcons.current, onChange = viewModel::setDrawnIcons)
}

@Composable
fun IconStyleRow(isDrawn: Boolean, onChange: (Boolean) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        title = stringResource(R.string.settings_icon_style),
        subtitle = stringResource(styleName(isDrawn)),
        onClick = { isChoosing = true }
    )
    if (isChoosing) {
        ChoiceDialog(
            title = stringResource(R.string.settings_icon_style),
            options = listOf(true, false),
            selected = isDrawn,
            label = { stringResource(styleName(it)) },
            onSelected = {
                isChoosing = false
                onChange(it)
            },
            onDismiss = { isChoosing = false }
        )
    }
}

private fun styleName(isDrawn: Boolean): Int =
    if (isDrawn) R.string.settings_icon_style_drawn else R.string.settings_icon_style_emoji
