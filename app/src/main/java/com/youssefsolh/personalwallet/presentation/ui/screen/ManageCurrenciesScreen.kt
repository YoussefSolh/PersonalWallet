package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.util.missingSecondRate
import com.youssefsolh.personalwallet.presentation.rates.MissingSecondRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.RatesCredit
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.TickWhenChanged
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.rates.SecondRateLines
import com.youssefsolh.personalwallet.presentation.ui.common.currencyLabel
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.common.formatRate
import com.youssefsolh.personalwallet.presentation.viewmodel.CurrencyUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.CurrencyViewModel

@Composable
fun ManageCurrenciesScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAddCurrency: () -> Unit,
    onNavigateToEditCurrency: (String) -> Unit,
    viewModel: CurrencyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ManageCurrenciesContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onAdd = onNavigateToAddCurrency,
        onEdit = onNavigateToEditCurrency,
        onMakeDefault = viewModel::setDefault,
        onDelete = viewModel::delete,
        onAutoRatesChanged = viewModel::setAutoRates,
        onUpdateRates = viewModel::updateRates,
        onUseSkippedRate = viewModel::useSkippedRate,
        onRetry = viewModel::retry,
        onMessageShown = viewModel::clearMessage
    )
}

/** The currencies, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageCurrenciesContent(
    state: CurrencyUiState,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (code: String) -> Unit,
    onMakeDefault: (code: String) -> Unit,
    onDelete: (code: String) -> Unit,
    onAutoRatesChanged: (Boolean) -> Unit,
    onUpdateRates: () -> Unit,
    onRetry: () -> Unit,
    onMessageShown: () -> Unit,
    onUseSkippedRate: (SkippedRate) -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, onMessageShown)
    var newDefaultCode by rememberSaveable { mutableStateOf<String?>(null) }
    TickWhenChanged(if (state.isLoading) null else state.currencies.size)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_currencies)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = {
            AddButton(label = stringResource(R.string.currency_add_title), onClick = onAdd)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = onRetry
            )

            else -> PageList(
                modifier = Modifier.padding(padding),
                // Room at the bottom so the last currency is not hidden behind the button
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // A single currency has nothing to be converted to
                if (state.currencies.size > 1) {
                    item(key = "rates") {
                        OnlineRatesCard(state, onAutoRatesChanged, onUpdateRates)
                    }
                }
                if (state.ratesToCheck.isNotEmpty()) {
                    item(key = "rates_to_check") {
                        RatesToCheckCard(state.ratesToCheck, onUseSkippedRate)
                    }
                }
                // Not the code alone: a restored backup can bring in one that is called like a card above
                items(state.currencies, key = { "currency_${it.code}" }) { currency ->
                    CurrencyRow(
                        currency = currency,
                        defaultCode = state.defaultCurrency?.code,
                        lacksSecondRate = state.currencies.missingSecondRate(currency) != null,
                        onEdit = { onEdit(currency.code) },
                        onMakeDefault = { newDefaultCode = currency.code },
                        onDelete = { onDelete(currency.code) }
                    )
                }
            }
        }
    }

    newDefaultCode?.let { code ->
        ConfirmDialog(
            title = stringResource(R.string.currency_make_default_title, code),
            message = stringResource(R.string.currency_make_default_message, code),
            confirmLabel = stringResource(R.string.currency_make_default),
            onConfirm = {
                newDefaultCode = null
                onMakeDefault(code)
            },
            onDismiss = { newDefaultCode = null }
        )
    }
}

/** Updating rates from the internet, with the credit the rates service asks for. */
@Composable
private fun OnlineRatesCard(state: CurrencyUiState, onAutoRatesChanged: (Boolean) -> Unit, onUpdate: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                title = stringResource(R.string.rates_auto_title),
                subtitle = stringResource(R.string.rates_auto_message),
                checked = state.autoRates,
                onCheckedChange = onAutoRatesChanged
            )
            state.ratesUpdatedAt?.let { time ->
                Text(
                    text = stringResource(R.string.rates_last_update, formatDateTime(time)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.isUpdatingRates) {
                ProgressRow(stringResource(R.string.rates_updating))
            } else {
                QuietButton(onClick = onUpdate) { Text(stringResource(R.string.rates_update_now)) }
            }
            RatesCredit()
        }
    }
}

/** Online rates that were not saved because they look wrong, next to the saved ones, for the user to decide. */
@Composable
private fun RatesToCheckCard(rates: List<Pair<Currency, SkippedRate>>, onUse: (SkippedRate) -> Unit) {
    OutlinedCard(
        // It appears after an update, above what the user is looking at: read it out then
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                SectionHeading(stringResource(R.string.rates_skipped_title))
            }
            Text(text = stringResource(R.string.rates_skipped_message), style = MaterialTheme.typography.bodyMedium)
            rates.forEach { (currency, skipped) ->
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = stringResource(
                            R.string.rates_skipped_saved,
                            formatRate(skipped.baseCode, currency.exchangeRateToDefault, currency.code)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(
                            R.string.rates_skipped_online,
                            formatRate(skipped.baseCode, skipped.rate, currency.code)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    TextButton(onClick = { onUse(skipped) }) {
                        Text(stringResource(R.string.rates_skipped_use, currency.code))
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyRow(
    currency: Currency,
    defaultCode: String?,
    /** Its online rate does not go with those that the other currencies are counted with. */
    lacksSecondRate: Boolean,
    onEdit: () -> Unit,
    onMakeDefault: () -> Unit,
    onDelete: () -> Unit
) {
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth().asButton()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = currencyLabel(currency),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = when {
                        currency.isDefault -> stringResource(R.string.currency_default)
                        currency.firstRate.signum() <= 0 || defaultCode == null -> stringResource(R.string.currency_no_rate)
                        else -> formatRate(defaultCode, currency.exchangeRateToDefault, currency.code)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!currency.isDefault && currency.firstRate.signum() > 0) {
                    Text(
                        text = rateOrigin(currency),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (defaultCode != null) {
                    SecondRateLines(currency, defaultCode)
                    if (lacksSecondRate) {
                        MissingSecondRateNote(stringResource(R.string.second_rate_missing_list, defaultCode, currency.code), Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (!currency.isDefault) {
                CurrencyMenu(currency = currency, onMakeDefault = onMakeDefault, onDelete = onDelete)
            }
        }
    }
}

/** Where the rate is from: "online" is only said about one that was really fetched, with the date. */
@Composable
private fun rateOrigin(currency: Currency): String {
    val fetched = currency.onlineSince
    return when {
        currency.isManualRate -> stringResource(R.string.currency_rate_own)
        fetched != null -> stringResource(R.string.currency_rate_online, formatDate(fetched))
        else -> stringResource(R.string.currency_rate_not_updated)
    }
}

@Composable
private fun CurrencyMenu(currency: Currency, onMakeDefault: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.cd_currency_more, currency.code))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.currency_make_default)) },
                onClick = {
                    open = false
                    onMakeDefault()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}
