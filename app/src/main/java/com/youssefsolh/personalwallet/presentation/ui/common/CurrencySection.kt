package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.missingSecondRate
import com.youssefsolh.personalwallet.presentation.rates.MissingSecondRateNote
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency

/**
 * The currency in a form. A tap calls [onChoose], which should open the list of all currencies,
 * see [WithCurrencyPicker]. For one that is [new] to the app there is also its exchange rate,
 * counted from the default currency [defaultCode]. The first currency of all needs none.
 */
@Composable
fun CurrencySection(
    selected: Currency?,
    onChoose: () -> Unit,
    new: NewCurrency?,
    defaultCode: String?,
    onRateChanged: (String) -> Unit,
    onFetchRate: () -> Unit,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    hint: String? = null,
    enabled: Boolean = true,
    /** Those of the app, for telling whether the rate of a [new] one goes with theirs. */
    currencies: List<Currency> = emptyList()
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerField(
            label = stringResource(R.string.wallet_currency_label),
            value = selected?.let { currencyLabel(it) },
            placeholder = stringResource(R.string.currency_select),
            onClick = onChoose,
            error = error,
            enabled = enabled
        )
        if (hint != null && error == null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        if (new != null && defaultCode != null) {
            RateSection(
                rate = new.rate,
                code = new.currency.code,
                defaultCode = defaultCode,
                onRateChanged = onRateChanged,
                onFetch = onFetchRate
            )
            if (currencies.missingSecondRate(new.toCurrency(now = 0L)) != null) {
                MissingSecondRateNote(
                    stringResource(R.string.second_rate_missing_later, defaultCode, new.currency.code, stringResource(R.string.settings_currencies))
                )
            }
        }
    }
}

/** "USD ($) – US Dollar" */
@Composable
fun currencyLabel(currency: Currency): String {
    val configuration = LocalConfiguration.current
    val described = remember(currency, configuration) { CurrencyCatalog.describe(currency) }
    return stringResource(R.string.currency_option, described.code, described.symbol, described.name)
}
