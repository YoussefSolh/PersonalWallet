package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.remote.rates.OpenExchangeRateSource
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.viewmodel.RateInput
import java.math.BigDecimal

/**
 * The exchange rate of the currency [code] in a form. It can be typed, fetched from the internet
 * or left empty, and is shown in both directions, so one typed the wrong way round is easy to notice.
 */
@Composable
fun RateSection(
    rate: RateInput,
    code: String,
    defaultCode: String,
    onRateChanged: (String) -> Unit,
    onFetch: () -> Unit,
    modifier: Modifier = Modifier,
    isOptional: Boolean = true,
    onDone: (() -> Unit)? = null
) {
    val value = rate.value
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberField(
            value = rate.text,
            onValueChange = onRateChanged,
            label = stringResource(R.string.currency_rate_label, defaultCode, 1),
            symbol = code,
            error = rate.error,
            hint = if (value != null) bothDirections(value, code, defaultCode) else stringResource(R.string.currency_rate_hint),
            onDone = onDone
        )
        if (isOptional && rate.text.isBlank()) {
            Text(
                text = stringResource(R.string.currency_rate_optional),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (rate.isFetching) {
            ProgressRow(stringResource(R.string.rates_updating))
        } else {
            OutlinedButton(onClick = onFetch) { Text(stringResource(R.string.currency_rate_fetch)) }
        }
        rate.fetchedAt?.let { time ->
            Text(
                text = stringResource(R.string.currency_rate_online, formatDate(time)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            RatesCredit()
        }
    }
}

/** "1 USD = 0.92 EUR, 1 EUR = 1.08696 USD". */
@Composable
private fun bothDirections(rate: BigDecimal, code: String, defaultCode: String): String = stringResource(
    R.string.currency_rate_preview,
    formatRate(defaultCode, rate, code),
    formatRate(code, BigDecimal.ONE.divide(rate, Currency.RATE_PRECISION), defaultCode)
)

/** The credit that the rates service asks for wherever its rates are used. */
@Composable
fun RatesCredit(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    TextButton(
        onClick = {
            AppLock.expectReturn()
            uriHandler.openUri(OpenExchangeRateSource.WEBSITE)
        },
        modifier = modifier
    ) {
        Text(stringResource(R.string.rates_credit))
    }
}
