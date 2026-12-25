package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.FocusAtStart
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.drop

/** A locked backup is to be restored and waits for its password. Holds no password itself, so it may be logged. */
data class PasswordQuestion(
    /** The last answer did not open it. */
    val wasWrong: Boolean = false,
    /** Whether an answer is right takes a moment to find out. The dialog stays open meanwhile, with what was typed. */
    val isChecking: Boolean = false,
    /** New backups on this phone are not locked. The dialog offers to lock them with the same password. */
    val canLockNew: Boolean = false
)

/**
 * Asks for the password of a locked backup, again and again until it is right or the user gives up. [onAnswer] gets a
 * copy of the password, to be wiped when it is no longer needed, and whether new backups are to be locked with it too.
 * Whoever moves to another phone would otherwise make readable backups there without noticing.
 */
@Composable
fun UnlockDialog(
    question: PasswordQuestion,
    onAnswer: (password: CharArray, lockNew: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val typed = rememberPassword("unlock")
    var isShown by remember { mutableStateOf(false) }
    var lockNew by remember { mutableStateOf(true) }
    // The error is about the last answer. It goes as soon as that is being changed
    var showsError by remember(question) { mutableStateOf(question.wasWrong && !question.isChecking) }
    LaunchedEffect(question) {
        snapshotFlow { typed.text.toString() }.drop(1).collect { showsError = false }
    }
    val focus = remember { FocusRequester() }

    val canAnswer = typed.text.isNotBlank() && !question.isChecking
    val answer = { if (canAnswer) onAnswer(typed.password(), lockNew && question.canLockNew) }

    val giveUp = withoutSaving(onDismiss)

    NoScreenshots()
    AlertDialog(
        onDismissRequest = giveUp,
        // Outside the dialog a finger only wants to close the keyboard
        properties = DialogProperties(dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.backup_unlock_title)) },
        text = {
            FocusAtStart(focus)
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.backup_unlock_text))
                PasswordField(
                    state = typed,
                    label = stringResource(R.string.backup_password_new),
                    isShown = isShown,
                    onShownChange = { isShown = it },
                    error = if (showsError) uiText(R.string.error_backup_wrong_password) else null,
                    modifier = Modifier.focusRequester(focus),
                    onDone = answer
                )
                if (question.canLockNew) {
                    CheckRow(
                        text = stringResource(R.string.backup_unlock_also_new),
                        checked = lockNew,
                        enabled = !question.isChecking,
                        onCheckedChange = { lockNew = it }
                    )
                }
                if (question.isChecking) ProgressRow(stringResource(R.string.backup_unlock_checking))
            }
        },
        confirmButton = {
            TextButton(onClick = answer, enabled = canAnswer) { Text(stringResource(R.string.backup_unlock_action)) }
        },
        dismissButton = {
            TextButton(onClick = giveUp) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun CheckRow(text: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(text = text, modifier = Modifier.weight(1f))
    }
}
