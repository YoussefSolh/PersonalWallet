package com.youssefsolh.personalwallet.presentation.pdf

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.pdf.PdfReportMaker
import com.youssefsolh.personalwallet.presentation.exporting.ExportStep
import com.youssefsolh.personalwallet.presentation.exporting.ReadyStep
import com.youssefsolh.personalwallet.presentation.exporting.WalletCard
import com.youssefsolh.personalwallet.presentation.exporting.WalletsDialog
import com.youssefsolh.personalwallet.presentation.exporting.WritingStep
import com.youssefsolh.personalwallet.presentation.exporting.sendIntent
import com.youssefsolh.personalwallet.presentation.home.DateRangeDialog
import com.youssefsolh.personalwallet.presentation.importing.BottomButton
import com.youssefsolh.personalwallet.presentation.importing.ImportCard
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.ui.screen.PeriodControls
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportPeriod
import com.youssefsolh.personalwallet.presentation.viewmodel.ReportsUiState

/** What the page can ask for. */
class PdfActions(
    val onPeriodSelected: (ReportPeriod) -> Unit = {},
    /** Two days as the calendar gives them. The second one is null when it is only one. */
    val onDatesSelected: (startPickerMillis: Long, endPickerMillis: Long?) -> Unit = { _, _ -> },
    val onPreviousPeriod: () -> Unit = {},
    val onNextPeriod: () -> Unit = {},
    /** Null for all wallets. */
    val onChooseWallets: (Set<String>?) -> Unit = {},
    val onChooseTransactions: (Boolean) -> Unit = {},
    val onTitleChanged: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun PdfScreen(route: PdfRoute, onNavigateBack: () -> Unit, viewModel: PdfViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown(route) }
    BackHandler(enabled = state.step == ExportStep.WRITING, onBack = viewModel::stop)

    val choosePlace = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PdfReportMaker.MIME_TYPE)) { place ->
        if (place != null) viewModel.save(place)
    }
    val shareTitle = stringResource(R.string.export_share)
    val subject = stringResource(R.string.pdf_report)
    PdfContent(
        state = state,
        actions = PdfActions(
            onPeriodSelected = viewModel::onPeriodSelected,
            onDatesSelected = viewModel::onDatesSelected,
            onPreviousPeriod = viewModel::onPreviousPeriod,
            onNextPeriod = viewModel::onNextPeriod,
            onChooseWallets = viewModel::chooseWallets,
            onChooseTransactions = viewModel::chooseTransactions,
            onTitleChanged = viewModel::onTitleChanged,
            onCreate = viewModel::create,
            onStop = viewModel::stop,
            onSave = { viewModel.nameForSaving()?.let { name -> leaving { choosePlace.launch(name) } } },
            onShare = {
                viewModel.send()?.let { address ->
                    val send = sendIntent(address, PdfReportMaker.MIME_TYPE, subject)
                    leaving { context.startActivity(Intent.createChooser(send, shareTitle)) }
                }
            },
            onClose = onNavigateBack,
            onMessageShown = viewModel::clearMessage
        )
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfContent(state: PdfUiState, actions: PdfActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pdf_title)) },
                navigationIcon = { BackButton(if (state.step == ExportStep.WRITING) actions.onStop else actions.onClose) }
            )
        },
        bottomBar = {
            if (state.step == ExportStep.CHOICE) {
                BottomButton(text = stringResource(R.string.export_create), enabled = state.range != null, onClick = actions.onCreate)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        when (state.step) {
            ExportStep.CHOICE -> ChoiceStep(state, actions, modifier)
            ExportStep.WRITING -> WritingStep(state.progress, actions.onStop, modifier)
            ExportStep.READY -> state.file?.let { file ->
                ReadyStep(
                    name = file.name,
                    detail = pluralStringResource(R.plurals.pdf_pages, file.pageCount, file.pageCount),
                    size = file.size,
                    isSaving = state.isSaving,
                    onSave = actions.onSave,
                    onShare = actions.onShare,
                    onClose = actions.onClose,
                    modifier = modifier
                )
            }
        }
    }
}

@Composable
private fun Hint(icon: ImageVector, text: String) = Row(
    modifier = Modifier.padding(horizontal = 16.dp).semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

private enum class PdfDialog { DATES, WALLETS }

@Composable
private fun ChoiceStep(state: PdfUiState, actions: PdfActions, modifier: Modifier) {
    var dialog by rememberSaveable { mutableStateOf<PdfDialog?>(null) }
    val focus = LocalFocusManager.current
    Column(modifier = modifier.imePadding().verticalScroll(rememberScrollState()).inTheMiddle()) {
        // The same choice as on the reports page, so nobody has to learn it twice
        state.range?.let { range ->
            PeriodControls(
                state = ReportsUiState(state.period, range.start, range.end, hasPeriod = true, canGoForward = state.canGoForward),
                actions = ReportsActions(
                    onPeriodSelected = actions.onPeriodSelected,
                    onPreviousPeriod = actions.onPreviousPeriod,
                    onNextPeriod = actions.onNextPeriod
                ),
                onPickRange = { dialog = PdfDialog.DATES }
            )
        }
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.pdf_intro), style = MaterialTheme.typography.bodyLarge)
            if (state.wallets.size > 1) {
                WalletCard(
                    chosen = state.chosenWallets,
                    note = stringResource(R.string.pdf_wallets_chosen_note),
                    onChooseAll = { actions.onChooseWallets(null) },
                    onPickWallets = { dialog = PdfDialog.WALLETS }
                )
            }
            ImportCard(title = null) {
                SwitchRow(
                    title = stringResource(R.string.pdf_transactions_title),
                    subtitle = stringResource(R.string.pdf_transactions_message),
                    checked = state.withTransactions,
                    onCheckedChange = actions.onChooseTransactions
                )
            }
            FormTextField(
                value = state.title,
                onValueChange = actions.onTitleChanged,
                label = stringResource(R.string.pdf_heading_label),
                hint = stringResource(R.string.pdf_heading_hint),
                onDone = { focus.clearFocus() }
            )
            Hint(Icons.Default.LockOpen, stringResource(R.string.pdf_readable))
            if (areAmountsHidden) Hint(Icons.Default.Visibility, stringResource(R.string.pdf_shows_amounts))
        }
    }
    when (dialog) {
        PdfDialog.DATES -> DateRangeDialog(
            initialStart = state.range?.start,
            initialEnd = state.range?.end,
            onConfirm = { start, end ->
                dialog = null
                actions.onDatesSelected(start, end)
            },
            onDismiss = { dialog = null }
        )

        PdfDialog.WALLETS -> WalletsDialog(
            wallets = state.wallets,
            chosen = state.chosenWalletIds.orEmpty(),
            onChosen = {
                dialog = null
                actions.onChooseWallets(it)
            },
            onDismiss = { dialog = null }
        )

        null -> Unit
    }
}
