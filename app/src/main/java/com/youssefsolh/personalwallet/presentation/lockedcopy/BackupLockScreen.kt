package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.PasswordProblem
import com.youssefsolh.personalwallet.domain.util.PasswordRules
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FORM_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.FormButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormPage
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.formBarHeight
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.drop

/** What the screen about the password for backups can ask for. Each password is a copy, to be wiped after use. */
class BackupLockActions(
    val onChoose: (password: CharArray, again: CharArray) -> Unit = { _, _ -> },
    val onCheck: (password: CharArray) -> Unit = {},
    /** The user wants another password, or rather not. */
    val onChoosing: (Boolean) -> Unit = {},
    val onTurnOff: () -> Unit = {},
    val onTyping: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun BackupLockScreen(onNavigateBack: () -> Unit, viewModel: BackupLockViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    NoScreenshots()

    val autofill = LocalAutofillManager.current
    val view = LocalView.current
    // Not again when the phone is turned
    var lastSaved by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.saved) {
        if (state.saved > lastSaved) {
            // Now the phone's password manager may offer to keep it, if the user has one
            autofill?.commit()
            view.confirmTick()
        }
        lastSaved = state.saved
    }

    BackupLockContent(
        state = state,
        actions = remember(viewModel) {
            BackupLockActions(
                onChoose = viewModel::choose,
                onCheck = viewModel::check,
                onChoosing = viewModel::setChoosing,
                onTurnOff = viewModel::turnOff,
                onTyping = viewModel::onTyping,
                onMessageShown = viewModel::clearMessage
            )
        },
        onNavigateBack = onNavigateBack
    )
}

/** The screen, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun BackupLockContent(state: BackupLockUiState, actions: BackupLockActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    if (state.isChoosing || state.lock == BackupLockState.OFF) {
        NewPassword(state, actions, snackbarHostState) {
            if (state.isChoosing) actions.onChoosing(false) else onNavigateBack()
        }
    } else {
        PasswordThereIs(state, actions, snackbarHostState, onNavigateBack)
    }
}

/** For the first password, and for another one instead of it. */
@Composable
private fun NewPassword(state: BackupLockUiState, actions: BackupLockActions, messages: SnackbarHostState, onLeave: () -> Unit) {
    val password = rememberPassword("new")
    val again = rememberPassword("again")
    val focusOnAgain = remember { FocusRequester() }
    var isShown by remember { mutableStateOf(false) }
    TypingEffect(password, again, onTyping = actions.onTyping)
    val isFirst = state.lock == BackupLockState.OFF
    // What is being saved goes on without this page, so then there is nothing to ask
    val hasChanges = !state.isBusy && (password.text.isNotEmpty() || again.text.isNotEmpty())
    val leave = askBeforeLeaving(hasChanges, if (state.isBusy) onLeave else withoutSaving(onLeave))
    BackHandler(enabled = !isFirst) { leave() }

    FormPage(
        title = stringResource(R.string.backup_password_title),
        onNavigateBack = leave,
        button = FormButton(
            text = stringResource(if (isFirst) R.string.backup_password_turn_on else R.string.backup_password_change_action),
            onClick = { if (!state.isBusy) actions.onChoose(password.password(), again.password()) },
            isBusy = state.isBusy,
            goesOnAlone = true
        ),
        messages = messages,
        spacing = 16.dp
    ) {
        Text(stringResource(if (isFirst) R.string.backup_password_intro else R.string.backup_password_change_text))
        NoteCard(
            icon = Icons.Default.Warning,
            text = stringResource(R.string.backup_password_warning),
            container = MaterialTheme.colorScheme.tertiaryContainer
        )
        PasswordField(
            state = password,
            label = stringResource(R.string.backup_password_new),
            isShown = isShown,
            onShownChange = { isShown = it },
            isNew = true,
            error = when (state.problem) {
                PasswordProblem.TOO_SHORT -> uiText(R.string.backup_password_too_short, PasswordRules.minLengthOf(password.text))
                PasswordProblem.TOO_COMMON -> uiText(R.string.backup_password_too_common)
                PasswordProblem.NOT_THE_SAME, null -> null
            },
            hint = if (PasswordRules.isNumber(password.text)) {
                stringResource(R.string.backup_password_hint_number)
            } else {
                stringResource(R.string.backup_password_hint, PasswordRules.MIN_LENGTH)
            },
            onNext = { focusOnAgain.requestFocus() }
        )
        PasswordField(
            state = again,
            label = stringResource(R.string.backup_password_again),
            isShown = isShown,
            modifier = Modifier.focusRequester(focusOnAgain),
            isNew = true,
            error = if (state.problem == PasswordProblem.NOT_THE_SAME) uiText(R.string.backup_password_different) else null,
            onDone = onSave
        )
        Text(text = stringResource(R.string.backup_password_keep), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What can be done with a password that new backups are locked with. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasswordThereIs(
    state: BackupLockUiState,
    actions: BackupLockActions,
    messages: SnackbarHostState,
    onNavigateBack: () -> Unit
) {
    val leave = withoutSaving(onNavigateBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_password_title)) },
                navigationIcon = { BackButton(leave) },
                expandedHeight = formBarHeight()
            )
        },
        // Above the keyboard. The scaffold has made room for the navigation bar already
        snackbarHost = { SnackbarHost(messages, Modifier.consumeWindowInsets(WindowInsets.navigationBars).imePadding()) }
    ) { padding ->
        if (state.lock == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .inTheMiddle(FORM_WIDTH)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.lock == BackupLockState.NEEDS_PASSWORD) KeyLost(state, actions, leave) else LockIsOn(state, actions, leave)
        }
    }
}

@Composable
private fun LockIsOn(state: BackupLockUiState, actions: BackupLockActions, onLeave: () -> Unit) {
    var turningOff by rememberSaveable { mutableStateOf(false) }

    NoteCard(
        icon = Icons.Default.Lock,
        title = stringResource(R.string.backup_password_on_title),
        text = stringResource(R.string.backup_password_on_text)
    )
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(stringResource(R.string.backup_password_try_title))
            Text(stringResource(R.string.backup_password_try_text))
            KnownPassword(state, actions, action = stringResource(R.string.backup_password_try_action), onLeave)
        }
    }
    ChooseAnother(state, actions)
    TextButton(onClick = { turningOff = true }, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.backup_password_turn_off))
    }

    if (turningOff) {
        ConfirmDialog(
            title = stringResource(R.string.backup_password_turn_off_title),
            message = stringResource(R.string.backup_password_turn_off_text),
            confirmLabel = stringResource(R.string.backup_password_turn_off),
            destructive = true,
            onConfirm = {
                turningOff = false
                actions.onTurnOff()
            },
            onDismiss = { turningOff = false }
        )
    }
}

/** No backups are made until the password is there again. Whoever does not know it any more can choose another. */
@Composable
private fun KeyLost(state: BackupLockUiState, actions: BackupLockActions, onLeave: () -> Unit) {
    NoteCard(
        icon = Icons.Default.Warning,
        title = stringResource(R.string.backup_password_lost_title),
        text = stringResource(R.string.backup_password_lost_text),
        container = MaterialTheme.colorScheme.errorContainer
    )
    KnownPassword(state, actions, action = stringResource(R.string.backup_password_lost_action), onLeave)
    ChooseAnother(state, actions)
}

@Composable
private fun ChooseAnother(state: BackupLockUiState, actions: BackupLockActions) {
    QuietButton(onClick = withoutSaving { actions.onChoosing(true) }, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.backup_password_change))
    }
}

/** A field for the password there is, and what came out when it was tried. */
@Composable
private fun KnownPassword(state: BackupLockUiState, actions: BackupLockActions, action: String, onLeave: () -> Unit) {
    val typed = rememberPassword("known")
    var isShown by remember { mutableStateOf(false) }
    TypingEffect(typed, onTyping = actions.onTyping)
    LaunchedEffect(state.wasRight) { if (state.wasRight == true) typed.clearText() }
    BackHandler(enabled = typed.text.isNotEmpty(), onBack = onLeave)
    val canCheck = typed.text.isNotBlank() && !state.isBusy
    val check = { if (canCheck) actions.onCheck(typed.password()) }

    PasswordField(
        state = typed,
        label = stringResource(R.string.backup_password_new),
        isShown = isShown,
        onShownChange = { isShown = it },
        error = if (state.wasRight == false) uiText(R.string.backup_password_wrong) else null,
        onDone = check
    )
    when {
        state.isChecking -> ProgressRow(stringResource(R.string.backup_unlock_checking))
        state.wasRight == true -> Right()
    }
    Button(onClick = check, enabled = canCheck, modifier = Modifier.fillMaxWidth()) { Text(action) }
}

@Composable
private fun Right() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.backup_password_right))
    }
}

/** Calls [onTyping] when something is typed, but not when the app empties a field. */
@Composable
private fun TypingEffect(vararg fields: TextFieldState, onTyping: () -> Unit) {
    val currentOnTyping by rememberUpdatedState(onTyping)
    LaunchedEffect(Unit) {
        snapshotFlow { fields.map { it.text.toString() } }.drop(1).collect { texts ->
            if (texts.any { it.isNotEmpty() }) currentOnTyping()
        }
    }
}

@Composable
private fun NoteCard(icon: ImageVector, text: String, title: String? = null, container: Color = Color.Unspecified) {
    val colors = if (container == Color.Unspecified) CardDefaults.cardColors() else CardDefaults.cardColors(containerColor = container)
    Card(modifier = Modifier.fillMaxWidth(), colors = colors) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, tint = LocalContentColor.current)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title != null) SectionHeading(title)
                Text(text)
            }
        }
    }
}
