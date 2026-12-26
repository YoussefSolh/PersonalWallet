package com.youssefsolh.personalwallet.presentation.exporting

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.TablesExporter
import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.home.DateRangeDialog
import com.youssefsolh.personalwallet.presentation.importing.BottomButton
import com.youssefsolh.personalwallet.presentation.importing.ImportCard
import com.youssefsolh.personalwallet.presentation.importing.RadioRow
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/** What the export screen can ask for. */
class ExportActions(
    val onChoosePeriod: (ExportPeriod) -> Unit = {},
    /** Two days as the calendar gives them. The second one is null when it is only one. */
    val onChooseDates: (startPickerMillis: Long, endPickerMillis: Long?) -> Unit = { _, _ -> },
    /** Null for all wallets. */
    val onChooseWallets: (Set<String>?) -> Unit = {},
    val onChoosePhotos: (Boolean) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onShare: () -> Unit = {},
    /** To the report as a PDF, for those who would rather read than count. */
    val onOpenPdf: () -> Unit = {},
    /** Out of the export. */
    val onClose: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun ExportScreen(onNavigateBack: () -> Unit, onOpenPdf: () -> Unit, viewModel: ExportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    BackHandler(enabled = state.step == ExportStep.WRITING, onBack = viewModel::stop)

    val choosePlace = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(TablesExporter.MIME_TYPE)) { place ->
        if (place != null) viewModel.save(place)
    }
    val shareTitle = stringResource(R.string.export_share)
    val subject = stringResource(R.string.export_readme_title, stringResource(R.string.app_name))
    ExportContent(
        state = state,
        actions = ExportActions(
            onChoosePeriod = viewModel::choosePeriod,
            onChooseDates = viewModel::chooseDates,
            onChooseWallets = viewModel::chooseWallets,
            onChoosePhotos = viewModel::choosePhotos,
            onCreate = viewModel::create,
            onStop = viewModel::stop,
            onSave = { viewModel.nameForSaving()?.let { name -> leaving { choosePlace.launch(name) } } },
            onShare = {
                viewModel.send()?.let { address ->
                    leaving { context.startActivity(Intent.createChooser(sendIntent(address, TablesExporter.MIME_TYPE, subject), shareTitle)) }
                }
            },
            onOpenPdf = onOpenPdf,
            onClose = onNavigateBack,
            onMessageShown = viewModel::clearMessage
        )
    )
}

internal fun sendIntent(address: Uri, mimeType: String, subject: String) = Intent(Intent.ACTION_SEND).apply {
    type = mimeType
    putExtra(Intent.EXTRA_STREAM, address)
    putExtra(Intent.EXTRA_SUBJECT, subject)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** The export screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportContent(state: ExportUiState, actions: ExportActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_export)) },
                navigationIcon = { BackButton(if (state.step == ExportStep.WRITING) actions.onStop else actions.onClose) }
            )
        },
        bottomBar = {
            if (state.step == ExportStep.CHOICE) {
                BottomButton(text = stringResource(R.string.export_create), enabled = true, onClick = actions.onCreate)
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
                    detail = pluralStringResource(R.plurals.transactions_found, file.transactionCount, file.transactionCount),
                    size = file.size,
                    isSaving = state.isSaving,
                    onSave = actions.onSave,
                    onShare = actions.onShare,
                    onClose = actions.onClose,
                    modifier = modifier,
                    warning = file.missingPhotoCount.takeIf { it > 0 }?.let { stringResource(R.string.export_photos_missing, formatCount(it)) }
                )
            }
        }
    }
}

private enum class ExportDialog { DATES, WALLETS }

@Composable
private fun ChoiceStep(state: ExportUiState, actions: ExportActions, modifier: Modifier) {
    var dialog by rememberSaveable { mutableStateOf<ExportDialog?>(null) }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(stringResource(R.string.export_all_intro), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = actions.onOpenPdf, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(stringResource(R.string.pdf_instead))
            }
        }
        PeriodCard(state, actions, onPickDates = { dialog = ExportDialog.DATES })
        if (state.wallets.size > 1) {
            WalletCard(
                chosen = state.chosenWallets,
                note = stringResource(R.string.export_wallets_note),
                onChooseAll = { actions.onChooseWallets(null) },
                onPickWallets = { dialog = ExportDialog.WALLETS }
            )
        }
        if (state.hasPhotos) {
            ImportCard(title = null) {
                SwitchRow(
                    title = stringResource(R.string.export_photos_title),
                    subtitle = stringResource(R.string.export_photos_message),
                    checked = state.withPhotos,
                    onCheckedChange = actions.onChoosePhotos
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(painterResource(R.drawable.symbol_lock_open), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.export_readable), style = MaterialTheme.typography.bodyMedium)
        }
    }
    when (dialog) {
        ExportDialog.DATES -> DateRangeDialog(
            initialStart = state.ranges[ExportPeriod.OWN_DATES]?.start,
            initialEnd = state.ranges[ExportPeriod.OWN_DATES]?.end,
            onConfirm = { start, end ->
                dialog = null
                actions.onChooseDates(start, end)
            },
            onDismiss = { dialog = null }
        )

        ExportDialog.WALLETS -> WalletsDialog(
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

@Composable
private fun PeriodCard(state: ExportUiState, actions: ExportActions, onPickDates: () -> Unit) {
    val context = LocalContext.current
    ImportCard(stringResource(R.string.export_period_title)) {
        Column(modifier = Modifier.selectableGroup()) {
            ExportPeriod.entries.forEach { period ->
                val isOwn = period == ExportPeriod.OWN_DATES
                val days = state.ranges[period]?.let { formatPeriod(context, it.start, it.end) }
                RadioRow(
                    label = stringResource(period.labelRes()),
                    selected = state.period == period,
                    // Dates of one's own need to be picked first
                    onClick = { if (isOwn) onPickDates() else actions.onChoosePeriod(period) },
                    detail = days ?: if (isOwn) stringResource(R.string.export_period_own_hint) else null
                )
            }
        }
        if (state.period != ExportPeriod.ALL) Note(stringResource(R.string.export_period_note))
    }
}

@StringRes
private fun ExportPeriod.labelRes(): Int = when (this) {
    ExportPeriod.ALL -> R.string.period_all
    ExportPeriod.THIS_YEAR -> R.string.period_this_year
    ExportPeriod.LAST_YEAR -> R.string.export_period_last_year
    ExportPeriod.LAST_MONTH -> R.string.period_last_month
    ExportPeriod.OWN_DATES -> R.string.export_period_own
}

/** [chosen] is null for all of them. The [note] says what a choice means. */
@Composable
internal fun WalletCard(chosen: List<Wallet>?, note: String, onChooseAll: () -> Unit, onPickWallets: () -> Unit) {
    ImportCard(stringResource(R.string.export_wallets_title)) {
        Column(modifier = Modifier.selectableGroup()) {
            RadioRow(
                label = stringResource(R.string.export_wallets_all),
                selected = chosen == null,
                onClick = onChooseAll
            )
            RadioRow(
                label = stringResource(R.string.export_wallets_some),
                selected = chosen != null,
                onClick = onPickWallets,
                detail = chosen?.let { wallets -> formatList(wallets.map { ownDirection(it.displayName()) }) }
            )
        }
        if (chosen != null) Note(note)
    }
}

/** What a choice means for the file. It is read out when it appears. */
@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
internal fun WalletsDialog(wallets: List<Wallet>, chosen: Set<String>, onChosen: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var ids by rememberSaveable { mutableStateOf(chosen.toList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_wallets_title)) },
        text = {
            LazyColumn {
                items(wallets, key = { it.id }) { wallet ->
                    WalletRow(wallet, isChosen = wallet.id in ids, onChange = { ids = if (it) ids + wallet.id else ids - wallet.id })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onChosen(ids.toSet()) }, enabled = ids.isNotEmpty()) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun WalletRow(wallet: Wallet, isChosen: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = isChosen, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked = isChosen, onCheckedChange = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = wallet.displayName(), style = MaterialTheme.typography.bodyLarge)
            // The currency tells two wallets with the same name apart
            Text(
                text = if (wallet.isGoal) stringResource(R.string.goal_wallet_line, wallet.currency) else wallet.currency,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun WritingStep(progress: Float, onStop: () -> Unit, modifier: Modifier) {
    CenteredPage(modifier) {
        PageTitle(stringResource(R.string.export_working))
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(formatPercent((progress * 100).toInt() / 100.0), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.export_working_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        QuietButton(onClick = onStop) { Text(stringResource(R.string.action_cancel)) }
    }
}

/** The file is there. The [detail] says how much is in it. */
@Composable
internal fun ReadyStep(
    name: String,
    detail: String,
    /** In bytes. */
    size: Long,
    isSaving: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    warning: String? = null
) {
    CenteredPage(modifier) {
        Icon(painterResource(R.drawable.symbol_check_circle), contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        PageTitle(stringResource(R.string.export_ready_title))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = name, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            // No line ends between the number and its unit
            val shownSize = Formatter.formatShortFileSize(LocalContext.current, size).replace(' ', '\u00A0')
            Text(
                text = "$detail · $shownSize",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (warning != null) {
            Text(
                text = warning,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
        Text(stringResource(R.string.export_ready_message), textAlign = TextAlign.Center)
        SubmitButton(text = stringResource(R.string.action_save), onClick = onSave, busy = isSaving)
        QuietButton(onClick = onShare, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.export_share))
        }
        TextButton(onClick = onClose) { Text(stringResource(R.string.action_done)) }
    }
}

@Composable
private fun CenteredPage(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).inTheMiddle().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) { content() }
}

/** Read out when it appears, because it can take a while until the file is there. */
@Composable
private fun PageTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        }
    )
}
