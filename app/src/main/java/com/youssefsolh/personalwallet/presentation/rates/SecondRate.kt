package com.youssefsolh.personalwallet.presentation.rates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.MissingSecondRate
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.bothDirections
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.formatRate
import com.youssefsolh.personalwallet.presentation.viewmodel.RateInput
import java.math.BigDecimal

/** The second rate of the currency [code] in its form, and once there is one, the switch that puts it to use. */
@Composable
fun SecondRateSection(
    rate: RateInput,
    isUsed: Boolean,
    code: String,
    defaultCode: String,
    onRateChanged: (String) -> Unit,
    onUsedChanged: (Boolean) -> Unit,
    missing: MissingSecondRate? = null,
    onDone: (() -> Unit)? = null
) {
    val value = rate.value
    if (missing != null) {
        MissingSecondRateNote(stringResource(R.string.second_rate_missing, defaultCode, code)) {
            if (missing.suggestion == null) {
                Text(stringResource(R.string.second_rate_missing_unknown), style = MaterialTheme.typography.bodyMedium)
            } else {
                QuietButton(
                    onClick = {
                        onRateChanged(missing.suggestion.toPlainString())
                        onUsedChanged(true)
                    }
                ) { Text(stringResource(R.string.second_rate_missing_use, formatRate(defaultCode, missing.suggestion, code))) }
            }
        }
    }
    NumberField(
        value = rate.text,
        onValueChange = onRateChanged,
        label = stringResource(R.string.second_rate_label, defaultCode, 1),
        symbol = code,
        error = rate.error,
        hint = when {
            value != null -> bothDirections(value, code, defaultCode)
            // That says it can be left empty
            missing != null -> null
            else -> stringResource(R.string.second_rate_hint)
        },
        onDone = onDone
    )
    if (value != null) {
        SwitchRow(
            title = stringResource(R.string.second_rate_use),
            subtitle = stringResource(if (isUsed) R.string.second_rate_on else R.string.second_rate_off),
            checked = isUsed,
            onCheckedChange = onUsedChanged
        )
    }
}

/** Says that a rate does not go with the others. It appears when a rate has been fetched, and is read out then. */
@Composable
fun MissingSecondRateNote(text: String, modifier: Modifier = Modifier, more: @Composable () -> Unit = {}) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            more()
        }
    }
}

/** In the list of currencies: the second rate of one that has it, and which of the two is in use. */
@Composable
fun SecondRateLines(currency: Currency, defaultCode: String) {
    val rate = currency.secondRate?.takeIf { currency.hasSecondRate } ?: return
    Text(
        text = stringResource(R.string.second_rate_line, formatRate(defaultCode, rate, currency.code)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = stringResource(if (currency.usesSecondRate) R.string.second_rate_on else R.string.second_rate_off),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * The one of the two rates that the user has tapped for a transfer. What arrives follows the amount that is sent from
 * then on, because the tap was about the rate and not about that one amount.
 */
enum class RateChoice {
    FIRST,
    SECOND;

    fun of(amounts: Pair<BigDecimal, BigDecimal>): BigDecimal = if (this == FIRST) amounts.first else amounts.second

    companion object {
        /** Null when [text] is neither of what arrives at the two rates: then the user has typed an amount of their own. */
        fun behind(text: String, amounts: Pair<BigDecimal, BigDecimal>?, decimals: Int): RateChoice? =
            amounts?.let { entries.firstOrNull { choice -> MoneyFormatter.plain(choice.of(it), decimals) == text } }

        /** From what FormMemory has kept in place of an amount. */
        fun named(text: String?): RateChoice? = entries.firstOrNull { it.name == text }
    }
}

/** What a transfer brings at the first rates and at the second ones. A tap puts it into the field for what arrived. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RateChoices(choices: Pair<BigDecimal, BigDecimal>, unit: MoneyUnit, onChosen: (String) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.second_rate_choice_first to choices.first,
            R.string.second_rate_choice_second to choices.second
        ).forEach { (label, amount) ->
            AssistChip(
                onClick = { onChosen(MoneyFormatter.plain(amount, unit.decimals)) },
                label = { Text(stringResource(label, formatOpenly(amount, unit))) }
            )
        }
    }
}
