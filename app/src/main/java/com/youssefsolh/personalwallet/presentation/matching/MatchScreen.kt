package com.youssefsolh.personalwallet.presentation.matching

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsButton
import com.youssefsolh.personalwallet.presentation.amounts.HideAmountsViewModel
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActionsViewModel
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsHost
import com.youssefsolh.personalwallet.presentation.home.rememberOpenTransaction
import com.youssefsolh.personalwallet.presentation.home.transactionActions
import com.youssefsolh.personalwallet.presentation.importing.BottomButton
import com.youssefsolh.personalwallet.presentation.importing.ColumnsStep
import com.youssefsolh.personalwallet.presentation.importing.FailureCard
import com.youssefsolh.personalwallet.presentation.importing.ImportActions
import com.youssefsolh.personalwallet.presentation.importing.ImportCard
import com.youssefsolh.personalwallet.presentation.importing.RadioRow
import com.youssefsolh.personalwallet.presentation.importing.transactionCount
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.WithCurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving

/** What the page can ask for. */
class MatchActions(
    val onChooseFile: () -> Unit = {},
    val onStop: () -> Unit = {},
    /** The questions about the columns are those of an import. */
    val columns: ImportActions = ImportActions(),
    val onChangeColumns: () -> Unit = {},
    val onChooseAccount: (FileWallet) -> Unit = {},
    val onChooseLine: (line: Int, isAdded: Boolean) -> Unit = { _, _ -> },
    val onChooseTarget: (line: Int, target: LineTarget) -> Unit = { _, _ -> },
    val onAnswerGroup: (key: String, answer: GroupAnswer) -> Unit = { _, _ -> },
    val onAskAgain: () -> Unit = {},
    val onBankChanged: (String) -> Unit = {},
    val onChooseChecked: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onAmountsHidden: (hidden: Boolean) -> Unit = {},
    /** One step back. */
    val onBack: () -> Unit = {},
    /** Out of the page. */
    val onClose: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun MatchScreen(
    walletId: String,
    onNavigateBack: () -> Unit,
    onEdit: (walletId: String, transactionId: String) -> Unit,
    onRepeat: (transactionId: String) -> Unit,
    onOpenDebts: () -> Unit,
    viewModel: MatchViewModel = hiltViewModel(),
    actionsViewModel: TransactionActionsViewModel = hiltViewModel(),
    hideAmountsViewModel: HideAmountsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val view = LocalView.current
    LaunchedEffect(walletId) { viewModel.start(walletId) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) {
            view.confirmTick()
            onNavigateBack()
        }
    }

    // Any type: some file apps do not know the types that banks use and would grey the files out
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openFile(uri)
    }
    val goBack = askBeforeLeaving(state.hasAnswers && state.isUnderway && state.work == null, viewModel::goBack)
    BackHandler(enabled = state.isUnderway && !state.isSaved, onBack = goBack)

    MatchContent(
        state = state,
        actions = MatchActions(
            onChooseFile = { if (!leaving { pickFile.launch(arrayOf("*/*")) }) viewModel.onNoPicker() },
            onStop = viewModel::stop,
            columns = ImportActions(
                onChooseColumn = viewModel::chooseColumn,
                onChooseTwoAmounts = viewModel::chooseTwoAmounts,
                onChooseDateOrder = viewModel::chooseDateOrder,
                onChooseDecimalSign = viewModel::chooseDecimalSign,
                onChoosePlainIsExpense = viewModel::choosePlainIsExpense,
                onChooseTypeWord = viewModel::chooseTypeWord,
                onChooseCurrency = viewModel::chooseCurrency,
                onChooseAlphabet = viewModel::chooseAlphabet,
                onFinishColumns = viewModel::finishColumns
            ),
            onChangeColumns = viewModel::changeColumns,
            onChooseAccount = viewModel::chooseAccount,
            onChooseLine = viewModel::chooseLine,
            onChooseTarget = viewModel::chooseTarget,
            onAnswerGroup = viewModel::answerGroup,
            onAskAgain = viewModel::askAgain,
            onBankChanged = viewModel::onBankChanged,
            onChooseChecked = viewModel::chooseChecked,
            onSave = viewModel::save,
            onAmountsHidden = hideAmountsViewModel::setHidden,
            onBack = goBack,
            onClose = onNavigateBack,
            onMessageShown = viewModel::onMessageShown
        ),
        transactionActions = transactionActions(actionsViewModel, onEdit, onRepeat, onOpenDebts)
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun MatchContent(state: MatchUiState, actions: MatchActions, transactionActions: TransactionActions) {
    WithCurrencyPicker(
        inApp = state.currencies,
        selectedCode = state.columns?.reading?.currency,
        onSelected = { actions.columns.onChooseCurrency(it.code) }
    ) { openCurrencies -> MatchSteps(state, actions, transactionActions, openCurrencies) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchSteps(state: MatchUiState, actions: MatchActions, transactionActions: TransactionActions, openCurrencies: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val openTransaction = rememberOpenTransaction()
    // While it is matched again after a change, the list stays where it is
    val isBusy = state.work != null && !(state.step == MatchStep.RESULT && state.work == MatchWork.READING)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.match_title)) },
                navigationIcon = { BackButton(if (state.isUnderway) actions.onBack else actions.onClose) },
                // Nobody can compare what they don't see
                actions = { if (areAmountsHidden) HideAmountsButton(actions.onAmountsHidden) }
            )
        },
        bottomBar = {
            when {
                isBusy -> Unit
                state.step == MatchStep.COLUMNS -> BottomButton(
                    text = stringResource(R.string.import_continue),
                    enabled = state.columns?.isComplete == true,
                    onClick = actions.columns.onFinishColumns
                )
                state.step == MatchStep.RESULT && state.result != null -> {
                    val count = state.result.settled.additions.size
                    BottomButton(
                        text = if (count == 0) {
                            stringResource(R.string.match_finish)
                        } else {
                            pluralStringResource(R.plurals.match_finish_adding, count, formatCount(count))
                        },
                        enabled = state.work == null && state.result.canBeSaved,
                        onClick = actions.onSave
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        val stateHolder = rememberSaveableStateHolder()
        when {
            state.work == MatchWork.SAVING -> BusyStep(stringResource(R.string.match_saving), state.progress, actions.onStop, modifier)
            state.step == MatchStep.START -> StartStep(state, actions, modifier)
            isBusy -> BusyStep(stringResource(R.string.import_reading), state.progress, actions.onStop, modifier)
            else -> stateHolder.SaveableStateProvider(state.step) {
                when (state.step) {
                    MatchStep.COLUMNS -> state.columns?.let { ColumnsStep(it, state.currencies, actions.columns, openCurrencies, modifier) }
                    MatchStep.ACCOUNT -> AccountStep(state, actions, modifier)
                    else -> state.result?.let { ResultStep(it, state.fileName, actions, openTransaction, modifier) }
                }
            }
        }
    }
    TransactionDetailsHost(openTransaction, state.result?.statement?.rows?.values.orEmpty().asSequence(), transactionActions, snackbarHostState)
}

@Composable
private fun StartStep(state: MatchUiState, actions: MatchActions, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        state.failure?.let { FailureCard(it) }
        state.wallet?.let { SectionHeading(it.displayName()) }
        Text(stringResource(R.string.match_intro), style = MaterialTheme.typography.bodyLarge)
        if (state.work == MatchWork.READING) {
            ProgressRow(stringResource(R.string.import_reading))
            state.progress?.let { progress -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
            TextButton(onClick = actions.onStop) { Text(stringResource(R.string.action_cancel)) }
        } else {
            Button(onClick = actions.onChooseFile, enabled = state.wallet != null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.import_choose_file))
            }
        }
        Text(
            text = stringResource(R.string.match_file_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AccountStep(state: MatchUiState, actions: MatchActions, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ImportCard(stringResource(R.string.match_account_title, state.wallet?.displayName().orEmpty())) {
            if (state.isOtherAccount) Text(stringResource(R.string.match_account_other))
            Column {
                state.accounts.forEach { (account, count) ->
                    RadioRow(
                        label = account.name.ifEmpty { stringResource(R.string.match_account_unnamed) },
                        detail = transactionCount(count),
                        selected = false,
                        onClick = { actions.onChooseAccount(account) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BusyStep(text: String, progress: Float?, onStop: () -> Unit, modifier: Modifier) {
    Column(modifier = modifier.inTheMiddle().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ProgressRow(text)
        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = onStop) { Text(stringResource(R.string.action_cancel)) }
    }
}
