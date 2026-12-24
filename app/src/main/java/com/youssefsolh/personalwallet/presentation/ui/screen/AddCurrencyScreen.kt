package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencyPicker
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.RateSection
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.supportingLine
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyViewModel
import java.math.BigDecimal
import java.math.RoundingMode

/** What the currency form can ask for. */
class AddCurrencyActions(
    val onCodeChanged: (String) -> Unit = {},
    val onNameChanged: (String) -> Unit = {},
    val onSymbolChanged: (String) -> Unit = {},
    val onDecimalsChanged: (Int) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onFetchRate: () -> Unit = {},
    val onUpdatedOnlineChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/**
 * Adds a currency, or edits [currencyCode] when one is given. A new one is chosen from the list
 * of all currencies, unless [isOwn] asks for the form of a currency that is not in there.
 */
@Composable
fun AddCurrencyScreen(
    onNavigateBack: () -> Unit,
    currencyCode: String? = null,
    isOwn: Boolean = false,
    onSaved: (code: String) -> Unit = {},
    viewModel: AddCurrencyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    val currentOnSaved by rememberUpdatedState(onSaved)

    LaunchedEffect(currencyCode) { viewModel.start(currencyCode, isOwn) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) {
            currentOnSaved(state.code)
            currentOnNavigateBack()
        }
    }

    if (state.isChoosing) {
        CurrencyPicker(
            inApp = state.inApp,
            selectedCode = null,
            onSelected = viewModel::onCurrencyChosen,
            onDismiss = onNavigateBack,
            onAddOwn = viewModel::startOwn
        )
        return
    }

    // The form was opened from the list, so back leads there
    val cameFromList = currencyCode == null && !isOwn && !state.isLoading
    BackHandler(enabled = cameFromList && !state.isSaved, onBack = viewModel::chooseAgain)
    val actions = remember(viewModel) {
        AddCurrencyActions(
            onCodeChanged = viewModel::onCodeChanged,
            onNameChanged = viewModel::onNameChanged,
            onSymbolChanged = viewModel::onSymbolChanged,
            onDecimalsChanged = viewModel::onDecimalsChanged,
            onRateChanged = viewModel::onRateChanged,
            onFetchRate = viewModel::fetchRate,
            onUpdatedOnlineChanged = viewModel::onUpdatedOnlineChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    AddCurrencyContent(
        // Until start() has run the state does not know it is an edit
        state = if (currencyCode != null) state.copy(isEditMode = true) else state,
        actions = actions,
        onNavigateBack = if (cameFromList) viewModel::chooseAgain else onNavigateBack
    )
}

/** The currency form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCurrencyContent(state: AddCurrencyUiState, actions: AddCurrencyActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isEditMode) R.string.currency_edit_title else R.string.currency_add_title))
                },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.isOwn) NameFields(state, actions) else KnownCurrency(state.name, state.code)
                WritingFields(state, actions)
                val defaultCode = state.defaultCode
                when {
                    state.isDefault -> Text(
                        text = stringResource(R.string.currency_default_rate_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // The first currency becomes the default, and needs no rate
                    defaultCode != null -> {
                        RateSection(
                            rate = state.rate,
                            code = state.code,
                            defaultCode = defaultCode,
                            onRateChanged = actions.onRateChanged,
                            onFetch = actions.onFetchRate,
                            isOptional = !state.needsRate
                        )
                        if (state.isEditMode) {
                            SwitchRow(
                                title = stringResource(R.string.currency_update_online),
                                subtitle = stringResource(
                                    if (state.isUpdatedOnline) R.string.currency_online_on else R.string.currency_online_off
                                ),
                                checked = state.isUpdatedOnline,
                                onCheckedChange = actions.onUpdatedOnlineChanged
                            )
                        }
                    }
                }
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.currency_submit),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isSaved
                )
            }
        }
    }
}

/** A currency of the world: what it is called need not be typed. */
@Composable
private fun KnownCurrency(name: String, code: String) {
    Column(modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(text = name, style = MaterialTheme.typography.titleLarge)
        Text(text = code, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NameFields(state: AddCurrencyUiState, actions: AddCurrencyActions) {
    OutlinedTextField(
        value = state.code,
        onValueChange = actions.onCodeChanged,
        label = { Text(stringResource(R.string.currency_code_label)) },
        enabled = !state.isEditMode,
        singleLine = true,
        isError = state.codeError != null,
        supportingText = supportingLine(
            state.codeError,
            if (state.isEditMode) null else stringResource(R.string.currency_code_hint)
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next
        ),
        modifier = Modifier.fillMaxWidth()
    )
    FormTextField(
        value = state.name,
        onValueChange = actions.onNameChanged,
        label = stringResource(R.string.currency_name_label),
        placeholder = stringResource(R.string.currency_name_hint),
        error = state.nameError
    )
}

/** The symbol and the decimals, with an amount to show what comes of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WritingFields(state: AddCurrencyUiState, actions: AddCurrencyActions) {
    val preview = state.preview
    FormTextField(
        value = state.symbol,
        onValueChange = actions.onSymbolChanged,
        label = stringResource(R.string.currency_symbol_label),
        placeholder = stringResource(R.string.currency_symbol_hint),
        error = state.symbolError,
        hint = state.sharingSymbol.takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.currency_symbol_shared, formatList(it), preview.shownSymbol) },
        imeAction = if (state.isDefault || state.defaultCode == null) ImeAction.Done else ImeAction.Next
    )
    Column {
        Text(text = stringResource(R.string.currency_decimals_label), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CurrencyDecimals.CHOICES.forEach { decimals ->
                ChoiceChip(
                    selected = decimals == state.decimals,
                    onClick = { actions.onDecimalsChanged(decimals) },
                    label = formatCount(decimals)
                )
            }
        }
        val sample = BigDecimal("1250.5").setScale(state.decimals, RoundingMode.DOWN)
        Text(
            text = stringResource(R.string.currency_decimals_hint, formatOpenly(sample, preview.unit)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
