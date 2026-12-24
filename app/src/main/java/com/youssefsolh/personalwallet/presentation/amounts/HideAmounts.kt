package com.youssefsolh.personalwallet.presentation.amounts

import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Hides all amounts in the app, or shows them again. */
@HiltViewModel
class HideAmountsViewModel @Inject constructor(
    private val store: HiddenAmountsStore,
    private val reminderNotifier: ReminderNotifier
) : ViewModel() {

    fun setHidden(hidden: Boolean) {
        // At once: somebody may be looking over the user's shoulder
        areAmountsHidden = hidden
        if (hidden) reminderNotifier.removeAmounts()
        viewModelScope.launch {
            resultOf { store.setHidden(hidden) }.onFailure { Log.w(TAG, "Saving whether amounts are hidden failed", it) }
        }
    }

    private companion object {
        const val TAG = "HideAmounts"
    }
}

/** The eye. One tap hides every amount in the app, and one more shows them again. */
@Composable
fun HideAmountsButton(
    onHiddenChanged: (hidden: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current
) {
    val hidden = areAmountsHidden
    IconButton(
        onClick = { onHiddenChanged(!hidden) },
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors(contentColor = color)
    ) {
        Icon(
            imageVector = if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = stringResource(if (hidden) R.string.amounts_show else R.string.amounts_hide)
        )
    }
}
