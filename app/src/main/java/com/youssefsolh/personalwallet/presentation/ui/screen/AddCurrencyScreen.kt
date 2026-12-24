package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatRate
import com.youssefsolh.personalwallet.presentation.ui.common.supportingLine
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCurrencyViewModel
import java.math.BigDecimal

/** What the currency form can ask for. */
class AddCurrencyActions(
    val onCodeChanged: (String) -> Unit = {},
    val onNameChanged: (String) -> Unit = {},
    val onSymbolChanged: (String) -> Unit = {},
    val onRateChanged: (String) -> Unit = {},
    val onOnlineRateChanged: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Adds a currency, or edits [currencyCode] when one is given. */
@Composable
fun AddCurrencyScreen(
    onNavigateBack: () -> Unit,
    currencyCode: String? = null,
    viewModel: AddCurrencyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(currencyCode) { viewModel.start(currencyCode) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    val actions = remember(viewModel) {
        AddCurrencyActions(
            onCodeChanged = viewModel::onCodeChanged,
            onNameChanged = viewModel::onNameChanged,
            onSymbolChanged = viewModel::onSymbolChanged,
            onRateChanged = viewModel::onRateChanged,
            onOnlineRateChanged = viewModel::onOnlineRateChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    AddCurrencyContent(
        // Until start() has run the state does not know it is an edit
        state = state.copy(isEditMode = currencyCode != null),
        actions = actions,
        onNavigateBack = onNavigateBack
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                FormTextField(
                    value = state.symbol,
                    onValueChange = actions.onSymbolChanged,
                    label = stringResource(R.string.currency_symbol_label),
                    placeholder = stringResource(R.string.currency_symbol_hint),
                    error = state.symbolError,
                    imeAction = if (state.isDefault) ImeAction.Done else ImeAction.Next
                )
                if (state.isDefault) {
                    Text(
                        text = stringResource(R.string.currency_default_rate_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    OutlinedTextField(
                        value = state.rate,
                        onValueChange = actions.onRateChanged,
                        label = { Text(stringResource(R.string.currency_rate_label, state.defaultCode, 1)) },
                        singleLine = true,
                        isError = state.rateError != null,
                        supportingText = supportingLine(state.rateError, ratePreview(state)),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SwitchRow(
                        title = stringResource(R.string.currency_online_label),
                        subtitle = stringResource(
                            if (state.isOnlineRate) R.string.currency_online_on else R.string.currency_online_off
                        ),
                        checked = state.isOnlineRate,
                        onCheckedChange = actions.onOnlineRateChanged
                    )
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

/** The rate in both directions, so one typed the wrong way round is easy to notice. */
@Composable
private fun ratePreview(state: AddCurrencyUiState): String {
    val rate = state.rateValue
    if (rate == null || state.code.isEmpty()) return stringResource(R.string.currency_rate_hint)
    val inverse = BigDecimal.ONE.divide(rate, Currency.RATE_PRECISION)
    return stringResource(
        R.string.currency_rate_preview,
        stringResource(R.string.currency_rate_value, state.defaultCode, formatRate(rate), state.code, 1),
        stringResource(R.string.currency_rate_value, state.code, formatRate(inverse), state.defaultCode, 1)
    )
}
