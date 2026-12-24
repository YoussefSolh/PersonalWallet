package com.youssefsolh.personalwallet.presentation.start

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencyPickerContent
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.UiText

/** What the app shows while it has no data and was not set up: one question, already answered, and a button. */
@Composable
fun FirstStartScreen(
    onStarted: () -> Unit,
    onHaveBackup: () -> Unit,
    viewModel: FirstStartViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnStarted by rememberUpdatedState(onStarted)
    LaunchedEffect(state.isReady) {
        if (state.isReady) currentOnStarted()
    }

    // Read again when the language changes: the names are in it
    val configuration = LocalConfiguration.current
    val currency = remember(configuration, state.currencyCode) { CurrencyCatalog.find(state.currencyCode) }
    var choosingCurrency by rememberSaveable { mutableStateOf(false) }

    if (choosingCurrency) {
        BackHandler { choosingCurrency = false }
        CurrencyPickerContent(
            currencies = remember(configuration) { CurrencyCatalog.all() },
            selectedCode = state.currencyCode,
            onSelected = {
                viewModel.chooseCurrency(it.code)
                choosingCurrency = false
            },
            onNavigateBack = { choosingCurrency = false }
        )
        return
    }

    val walletName = stringResource(R.string.first_wallet_name)
    FirstStartContent(
        currency = currency,
        isStarting = state.isStarting,
        error = state.error,
        onChangeCurrency = { choosingCurrency = true },
        onStart = { if (currency != null) viewModel.start(currency, walletName) },
        onHaveBackup = onHaveBackup
    )
}

/** The first screen, drawn from its values alone so it can be previewed and screenshot-tested. */
@Composable
fun FirstStartContent(
    currency: CatalogCurrency?,
    isStarting: Boolean,
    error: UiText?,
    onChangeCurrency: () -> Unit,
    onStart: () -> Unit,
    onHaveBackup: () -> Unit
) {
    // There is no top bar, so it keeps clear of the system bars itself
    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(painter = painterResource(R.drawable.app_mark), contentDescription = null)
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.first_start_message),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            PickerField(
                label = stringResource(R.string.first_start_currency_label),
                value = currency?.let { stringResource(R.string.currency_option, it.code, it.symbol, it.name) },
                placeholder = stringResource(R.string.currency_select),
                onClick = onChangeCurrency,
                enabled = !isStarting
            )
            if (error != null) InlineError(error, modifier = Modifier.fillMaxWidth())
            SubmitButton(
                text = stringResource(R.string.first_start_begin),
                onClick = onStart,
                busy = isStarting,
                enabled = currency != null
            )
            TextButton(
                onClick = onHaveBackup,
                enabled = !isStarting,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.first_start_have_backup)) }
        }
    }
}
