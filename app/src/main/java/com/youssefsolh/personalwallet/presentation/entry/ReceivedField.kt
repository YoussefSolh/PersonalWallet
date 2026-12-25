package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.rates.RateChoices
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import java.math.BigDecimal

/** What arrived in a wallet with another currency. It follows the rate until the user knows better: the bank has a rate of its own. */
@Composable
internal fun ReceivedField(
    text: String,
    onChanged: (String) -> Unit,
    unit: MoneyUnit,
    /** What arrives at the rate the app knows. Null as long as there is nothing to convert. */
    expected: BigDecimal?,
    hasRate: Boolean,
    isTyped: Boolean,
    modifier: Modifier = Modifier,
    /** An edited transfer goes on with the rate it was recorded at. */
    keepsRecordedRate: Boolean = false,
    error: UiText? = null,
    /** What arrives at the first and at the second rate, when there are two. */
    choices: Pair<BigDecimal, BigDecimal>? = null,
    onDone: (() -> Unit)? = null
) = Column(modifier = modifier) {
    AmountField(
        value = text,
        onValueChange = onChanged,
        label = stringResource(R.string.transfer_received_label),
        unit = unit,
        error = error,
        hint = when {
            !hasRate -> stringResource(R.string.transfer_received_no_rate)
            // It comes of the amount on the form, which can be seen as well
            isTyped && expected != null -> stringResource(
                if (keepsRecordedRate) R.string.received_recorded_rate else R.string.transfer_received_rate,
                formatOpenly(expected, unit)
            )
            keepsRecordedRate -> stringResource(R.string.received_recorded_hint)
            else -> stringResource(R.string.transfer_received_hint)
        },
        imeAction = ImeAction.Done,
        onDone = onDone
    )
    choices?.let { RateChoices(it, unit, onChanged) }
}
