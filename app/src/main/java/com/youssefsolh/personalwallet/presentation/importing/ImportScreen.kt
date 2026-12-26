package com.youssefsolh.personalwallet.presentation.importing

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.CategoryChoice
import com.youssefsolh.personalwallet.domain.importing.CategoryUse
import com.youssefsolh.personalwallet.domain.importing.DateOrder
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.importing.UndoableImport
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.FORM_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving

/** What the import screens can ask for. */
class ImportActions(
    val onChooseFile: () -> Unit = {},
    val onUndoImport: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onChooseColumn: (ImportField, Int?) -> Unit = { _, _ -> },
    val onChooseTwoAmounts: (Boolean) -> Unit = {},
    val onChooseDateOrder: (DateOrder) -> Unit = {},
    val onChooseDecimalSign: (Char) -> Unit = {},
    val onChoosePlainIsExpense: (Boolean) -> Unit = {},
    val onChooseTypeWord: (String, RowKind) -> Unit = { _, _ -> },
    val onChooseCurrency: (String) -> Unit = {},
    val onChooseAlphabet: (Alphabet) -> Unit = {},
    val onFinishColumns: () -> Unit = {},
    val onChangeColumns: () -> Unit = {},
    /** Tells what choosing a wallet would mean, without choosing it. */
    val onTryWallet: suspend (FileWallet, Wallet) -> WalletPlan? = { _, _ -> null },
    val onChooseWallet: (FileWallet, WalletChoice) -> Unit = { _, _ -> },
    val onChooseCategory: (CategoryUse, CategoryChoice) -> Unit = { _, _ -> },
    val onChooseDuplicates: (Boolean) -> Unit = {},
    val onChooseFuture: (Boolean) -> Unit = {},
    val onShowCategories: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    /** One step back. */
    val onBack: () -> Unit = {},
    /** Out of the import. */
    val onClose: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun ImportScreen(onNavigateBack: () -> Unit, viewModel: ImportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Any type: some file apps do not know .csv files and would grey them out
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openFile(uri)
    }
    val goBack = askBeforeLeaving(state.losesAnswers, viewModel::goBack)
    BackHandler(enabled = state.isUnderway, onBack = goBack)

    ImportContent(
        state = state,
        actions = ImportActions(
            onChooseFile = { if (!leaving { pickFile.launch(arrayOf("*/*")) }) viewModel.onNoPicker() },
            onUndoImport = viewModel::undoLastImport,
            onStop = viewModel::stop,
            onChooseColumn = viewModel::chooseColumn,
            onChooseTwoAmounts = viewModel::chooseTwoAmounts,
            onChooseDateOrder = viewModel::chooseDateOrder,
            onChooseDecimalSign = viewModel::chooseDecimalSign,
            onChoosePlainIsExpense = viewModel::choosePlainIsExpense,
            onChooseTypeWord = viewModel::chooseTypeWord,
            onChooseCurrency = viewModel::chooseCurrency,
            onChooseAlphabet = viewModel::chooseAlphabet,
            onFinishColumns = viewModel::finishColumns,
            onChangeColumns = viewModel::changeColumns,
            onTryWallet = viewModel::tryWallet,
            onChooseWallet = viewModel::chooseWallet,
            onChooseCategory = viewModel::chooseCategory,
            onChooseDuplicates = viewModel::chooseDuplicates,
            onChooseFuture = viewModel::chooseFuture,
            onShowCategories = viewModel::showCategories,
            onSave = viewModel::save,
            onStartOver = viewModel::startOver,
            onBack = goBack,
            onClose = onNavigateBack,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** The import screens, drawn from state alone so they can be previewed and screenshot-tested. */
@Composable
fun ImportContent(state: ImportUiState, actions: ImportActions) {
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.columns?.reading?.currency,
        onSelected = { actions.onChooseCurrency(it.code) }
    ) { openCurrencies -> ImportSteps(state, actions, openCurrencies) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportSteps(state: ImportUiState, actions: ImportActions, openCurrencies: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val isBusy = state.work != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.step == ImportStep.CATEGORIES) R.string.settings_categories else R.string.settings_import
                        )
                    )
                },
                navigationIcon = { BackButton(if (state.isUnderway) actions.onBack else actions.onClose) }
            )
        },
        bottomBar = {
            when {
                isBusy -> Unit
                state.step == ImportStep.COLUMNS -> BottomButton(
                    text = stringResource(R.string.import_continue),
                    enabled = state.columns?.isComplete == true,
                    onClick = actions.onFinishColumns
                )
                state.step == ImportStep.PREVIEW && state.preview != null -> {
                    val count = state.preview.plan.entries.size
                    BottomButton(
                        text = if (count == 0) {
                            stringResource(R.string.import_nothing)
                        } else {
                            pluralStringResource(R.plurals.import_add, count, formatCount(count))
                        },
                        enabled = state.preview.plan.isReady,
                        onClick = actions.onSave
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        // Coming back from the categories, the preview is where it was
        val stateHolder = rememberSaveableStateHolder()
        when {
            state.work == ImportWork.SAVING -> SavingStep(state.progress, actions.onStop, modifier)
            state.step == ImportStep.START -> StartStep(state, actions, modifier)
            state.step == ImportStep.DONE -> DoneStep(state, actions, modifier)
            isBusy -> ReadingStep(state.progress, modifier)
            else -> stateHolder.SaveableStateProvider(state.step) {
                when (state.step) {
                    ImportStep.COLUMNS -> state.columns?.let { ColumnsStep(it, state.currencies, actions, openCurrencies, modifier) }
                    ImportStep.PREVIEW -> state.preview?.let { PreviewStep(it, state.fileName, state.currencies, actions, modifier) }
                    else -> state.preview?.let { CategoriesStep(it, actions, modifier) }
                }
            }
        }
    }
}

/** The one button that leads on. It stays in sight however long the page is. */
@Composable
internal fun BottomButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .inTheMiddle(FORM_WIDTH)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .heightIn(min = 48.dp)
        ) { Text(text = text, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun StartStep(state: ImportUiState, actions: ImportActions, modifier: Modifier) {
    var isUndoing by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        state.failure?.let { FailureCard(it) }
        Text(stringResource(R.string.import_intro), style = MaterialTheme.typography.bodyLarge)
        when (state.work) {
            ImportWork.READING -> {
                ProgressRow(stringResource(R.string.import_reading))
                state.progress?.let { progress -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
                TextButton(onClick = actions.onStop) { Text(stringResource(R.string.action_cancel)) }
            }
            ImportWork.UNDOING -> ProgressRow(stringResource(R.string.import_undoing))
            else -> Button(onClick = actions.onChooseFile, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.import_choose_file))
            }
        }
        state.lastImport?.let { last -> LastImportCard(last, enabled = state.work == null, onUndo = { isUndoing = true }) }
        ImportCard(stringResource(R.string.import_steps_title)) {
            listOf(R.string.import_step_export, R.string.import_step_format, R.string.import_step_choose).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                    Text(text = formatCount(index + 1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(step))
                }
            }
        }
        ImportCard(stringResource(R.string.import_apps_title)) {
            Text(stringResource(R.string.import_apps_message, formatList(SourceApp.entries.mapNotNull { it.title }.sorted())))
        }
        ImportCard(stringResource(R.string.import_content_title)) {
            Text(stringResource(R.string.import_content_message))
            Text(stringResource(R.string.import_content_left_out))
        }
    }
    if (isUndoing) UndoDialog(state.lastImport, onConfirm = actions.onUndoImport, onClose = { isUndoing = false })
}

/** Why a file can't be used, and what to do about it. */
@Composable
internal fun FailureCard(text: UiText) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.symbol_error), contentDescription = null)
            Text(text.asString())
        }
    }
}

@Composable
private fun LastImportCard(last: UndoableImport, enabled: Boolean, onUndo: () -> Unit) {
    ImportCard(stringResource(R.string.import_last_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                pluralStringResource(
                    R.plurals.import_last_message, last.import.count, formatCount(last.import.count), formatDate(last.import.time)
                )
            )
            last.import.app?.let { app ->
                Text(
                    text = stringResource(R.string.import_from_app, app.name()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        QuietButton(onClick = onUndo, enabled = enabled) { Text(stringResource(R.string.import_undo)) }
    }
}

/** Says what will go before it goes. */
@Composable
internal fun UndoDialog(last: UndoableImport?, onConfirm: () -> Unit, onClose: () -> Unit) {
    val state = last?.state ?: return
    val message = pluralStringResource(R.plurals.import_undo_message, state.count, formatCount(state.count))
    val changed = if (state.changed > 0) pluralStringResource(R.plurals.import_undo_changed, state.changed, formatCount(state.changed)) else null
    ConfirmDialog(
        title = stringResource(R.string.import_undo_title),
        message = listOfNotNull(message, changed).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.import_undo),
        destructive = true,
        onConfirm = {
            onClose()
            onConfirm()
        },
        onDismiss = onClose
    )
}

@Composable
private fun ReadingStep(progress: Float?, modifier: Modifier) {
    Column(modifier = modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ProgressRow(stringResource(R.string.import_reading))
        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SavingStep(progress: Float?, onStop: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.import_saving),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.fillMaxWidth())
        Text(formatPercent(((progress ?: 0f) * 100).toInt() / 100.0), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.import_saving_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        QuietButton(onClick = onStop) { Text(stringResource(R.string.action_cancel)) }
    }
}

@Composable
private fun DoneStep(state: ImportUiState, actions: ImportActions, modifier: Modifier) {
    var isUndoing by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(painterResource(R.drawable.symbol_check_circle), contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            text = pluralStringResource(R.plurals.import_done_title, state.addedCount, formatCount(state.addedCount)),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(stringResource(R.string.import_done_message), textAlign = TextAlign.Center)
        if (state.lacksDebts) {
            Text(stringResource(R.string.share_import_debts, stringResource(R.string.debt_no_wallet)), textAlign = TextAlign.Center)
        }
        if (state.work == ImportWork.UNDOING) {
            ProgressRow(stringResource(R.string.import_undoing))
        } else {
            Button(onClick = actions.onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_done))
            }
            QuietButton(onClick = actions.onStartOver, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.import_another))
            }
            if (state.lastImport != null) TextButton(onClick = { isUndoing = true }) { Text(stringResource(R.string.import_undo)) }
        }
    }
    if (isUndoing) UndoDialog(state.lastImport, onConfirm = actions.onUndoImport, onClose = { isUndoing = false })
}
