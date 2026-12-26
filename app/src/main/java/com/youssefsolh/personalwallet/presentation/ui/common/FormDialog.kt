package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/**
 * A form that is small enough for a dialog. While there is something on it that would be lost, Back
 * asks first, and a tap beside it does nothing. "Cancel" is clear enough without a question.
 *
 * [hasChanges] comes from the FormMemory of the view model.
 */
@Composable
fun FormDialog(
    title: String,
    hasChanges: Boolean,
    isBusy: Boolean,
    onSave: () -> Unit,
    onClose: () -> Unit,
    fields: @Composable ColumnScope.() -> Unit
) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    if (isAsking && hasChanges) {
        DiscardDialog(onDiscard = onClose, onKeep = { isAsking = false })
        return
    }
    AlertDialog(
        onDismissRequest = {
            when {
                isBusy -> Unit
                hasChanges -> isAsking = true
                else -> onClose()
            }
        },
        properties = DialogProperties(dismissOnClickOutside = !hasChanges),
        title = { Text(title) },
        text = {
            SpokenAmounts()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = fields
            )
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !isBusy) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onClose, enabled = !isBusy) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
