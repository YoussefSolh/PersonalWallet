package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.LeftUntilPayDay
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.ui.HoldStartScreen

/**
 * The card on Home. What is returned draws it, or nothing when there is nothing to tell. To be
 * called where Home gets its state, so that the card is worked out together with the rest of Home
 * and is there from the start, without pushing down what is below it.
 */
@Composable
fun leftCard(onOpen: (route: Any) -> Unit, viewModel: LeftViewModel = hiltViewModel()): @Composable () -> Unit {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (state.isLoading) HoldStartScreen()
    return {
        state.overview?.takeIf { it.isCardShown }?.let { overview ->
            LeftCard(
                overview = overview,
                onOpen = { onOpen(LeftRoute) },
                onPayDayChosen = viewModel::choosePayDay,
                onDismiss = { viewModel.showOnHome(false) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
            )
        }
    }
}

/** How much is left, or the question when pay day is as long as nobody knows. */
@Composable
fun LeftCard(
    overview: LeftOverview,
    onOpen: () -> Unit,
    onPayDayChosen: (PayDay) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val left = overview.left
    if (left == null) {
        PayDayQuestion(overview, onPayDayChosen, modifier, onDismiss)
    } else {
        Card(onClick = onOpen, modifier = modifier.fillMaxWidth().asButton()) {
            LeftNumber(
                left = left,
                style = MaterialTheme.typography.headlineMedium,
                quiet = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
            )
        }
    }
}

/** The number with what it stands for and until when. What is missing is said just as calmly as what is left. */
@Composable
internal fun LeftNumber(
    left: LeftUntilPayDay,
    style: TextStyle,
    modifier: Modifier = Modifier,
    quiet: Color = LocalContentColor.current
) {
    val isMissing = left.amount.signum() < 0
    Column(modifier = modifier) {
        Text(
            text = stringResource(if (isMissing) R.string.left_missing_title else R.string.left_title),
            style = MaterialTheme.typography.titleSmall
        )
        FittingText(text = formatMoney(left.amount.abs(), left.unit), style = style)
        Text(text = untilText(left), style = MaterialTheme.typography.bodyMedium, color = quiet)
        WithoutRateNote(left.withoutRate.currencies, color = quiet)
    }
}

/** Asks for the pay day. The likely answers take one tap. With [onDismiss] the question can be sent away for good. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PayDayQuestion(
    overview: LeftOverview,
    onChosen: (PayDay) -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 20.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = stringResource(R.string.left_ask_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 12.dp)
                        .semantics { heading() }
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_left_ask_close))
                    }
                }
            }
            Text(
                text = stringResource(R.string.left_ask_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 20.dp)
            )
            FlowRow(
                modifier = Modifier.padding(top = 8.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                overview.incomes.take(MOST_INCOMES).forEach { income ->
                    Answer("${income.name.asString()} · ${dayText(income.day, overview.today)}") { onChosen(PayDay.Income(income.rule.id)) }
                }
                if (overview.incomes.isEmpty()) {
                    Answer(stringResource(R.string.left_ask_first)) { onChosen(PayDay.DayOfMonth(1)) }
                    Answer(stringResource(R.string.left_ask_last)) { onChosen(PayDay.DayOfMonth(LAST_DAY)) }
                }
                Answer(stringResource(R.string.left_ask_other)) { isChoosing = true }
            }
        }
    }
    if (isChoosing) PayDayDialog(overview, onChosen, onDismiss = { isChoosing = false })
}

@Composable
private fun Answer(text: String, onClick: () -> Unit) = FilledTonalButton(
    onClick = onClick,
    // Less than usual, so that two short answers are beside each other
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) { Text(text) }

private const val MOST_INCOMES = 3

/** The 31st, which is the last day of a shorter month. */
private const val LAST_DAY = 31
