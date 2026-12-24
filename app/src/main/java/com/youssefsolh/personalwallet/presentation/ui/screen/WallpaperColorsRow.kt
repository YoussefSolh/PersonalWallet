package com.youssefsolh.personalwallet.presentation.ui.screen

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.LookSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WallpaperColorsViewModel @Inject constructor(private val lookSettings: LookSettings) : ViewModel() {

    val enabled: StateFlow<Boolean> = lookSettings.wallpaperColors
        .stateIn(viewModelScope, SharingStarted.Eagerly, lookSettings.look.value?.wallpaperColors ?: false)

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { lookSettings.setWallpaperColors(enabled) }
    }
}

/** The setting for colours from the wallpaper. Not there on versions of Android that have none. */
@Composable
fun WallpaperColorsRow() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val viewModel: WallpaperColorsViewModel = hiltViewModel()
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    WallpaperColorsRow(enabled = enabled, onEnabledChange = viewModel::setEnabled)
}

@Composable
fun WallpaperColorsRow(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    SettingsSwitchRow(
        title = stringResource(R.string.settings_wallpaper_colors),
        subtitle = stringResource(R.string.settings_wallpaper_colors_hint),
        checked = enabled,
        enabled = true,
        onCheckedChange = onEnabledChange
    )
}
