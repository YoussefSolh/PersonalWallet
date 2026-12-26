package com.youssefsolh.personalwallet.presentation.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionAnswer
import com.youssefsolh.personalwallet.domain.question.QuestionKind
import com.youssefsolh.personalwallet.domain.question.QuestionPeriod
import com.youssefsolh.personalwallet.domain.question.countsAsReports
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsRoute
import com.youssefsolh.personalwallet.presentation.home.TransactionListRoute
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.people.PersonRoute
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetRoute
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import java.math.BigDecimal

/** The list with just the entries that an answer counts. */
internal fun Question.toRoute(period: QuestionPeriod? = this.period) = TransactionListRoute(
    type = type?.name,
    categoryId = categoryId,
    start = period?.let { LocalDays.start(it.first) },
    end = period?.let { LocalDays.end(it.last) },
    onlyInReports = countsAsReports,
    tag = tag,
    debitCardId = debitCardId,
    walletId = walletId,
    words = text
)

@Composable
internal fun periodText(period: QuestionPeriod): String =
    formatPeriod(LocalContext.current, LocalDays.start(period.first), LocalDays.end(period.last))

/** The answer, large enough to be seen first, and the way to what is behind it. */
@Composable
internal fun AnswerCard(question: Question, answer: QuestionAnswer?, things: AskedThings, actions: AskActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        if (answer == null) {
            ProgressRow(stringResource(R.string.state_loading), Modifier.padding(16.dp))
            return@Card
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Read out as soon as it is there, and as one: what was asked is below it
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when (answer) {
                is QuestionAnswer.Total -> TotalAnswer(question, answer)
                is QuestionAnswer.Average -> AverageAnswer(question, answer)
                is QuestionAnswer.Biggest -> BiggestAnswer(answer, things)
                is QuestionAnswer.Balance -> BalanceAnswer(answer)
                is QuestionAnswer.OpenWithPerson -> PersonAnswer(answer)
                is QuestionAnswer.BudgetsLeft -> BudgetAnswer(answer)
                is QuestionAnswer.Comparison -> ComparisonAnswer(question, answer)
            }
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalAlignment = Alignment.Start) {
            Ways(question, answer, actions.onOpen)
        }
    }
}

@Composable
private fun Way(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(text) }

/** To the entries, the budget or the person that the answer is about. Nothing leads to an empty list. */
@Composable
private fun Ways(question: Question, answer: QuestionAnswer, onOpen: (Any) -> Unit) {
    val show = stringResource(R.string.reports_show_transactions)
    when (answer) {
        is QuestionAnswer.Total -> if (answer.count > 0) Way(show) { onOpen(question.toRoute()) }
        is QuestionAnswer.Average -> if (answer.total.count > 0) Way(show) { onOpen(question.toRoute(answer.period)) }
        is QuestionAnswer.Biggest -> answer.entry?.let { entry ->
            Way(stringResource(R.string.ask_open_entry)) { onOpen(TransactionDetailsRoute(entry.transaction.id)) }
            Way(show) { onOpen(question.toRoute()) }
        }
        is QuestionAnswer.Balance -> question.walletId?.let { id -> Way(show) { onOpen(TransactionListRoute(walletId = id, onlyInReports = false)) } }
        is QuestionAnswer.OpenWithPerson -> question.person?.let { name -> Way(stringResource(R.string.debts_title)) { onOpen(PersonRoute(name)) } }
        is QuestionAnswer.BudgetsLeft ->
            if (answer.budgets.isEmpty()) {
                Way(stringResource(R.string.budget_add)) { onOpen(EditBudgetRoute()) }
            } else {
                answer.budgets.forEach { status -> Way(show) { onOpen(transactionsOf(status)) } }
            }
        is QuestionAnswer.Comparison -> listOfNotNull(question.period to answer.later, question.comparedWith to answer.earlier).forEach { (period, total) ->
            if (period != null && total.count > 0) Way(stringResource(R.string.ask_show_period, periodText(period))) { onOpen(question.toRoute(period)) }
        }
    }
}

@Composable
private fun Large(text: String) = FittingText(text = text, style = MaterialTheme.typography.headlineMedium)

@Composable
private fun Line(text: String) = Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun countText(count: Int): String = pluralStringResource(R.plurals.transactions_found, count, count)

@Composable
private fun Nothing() = Text(stringResource(R.string.ask_nothing), style = MaterialTheme.typography.titleMedium)

@Composable
private fun TotalAnswer(question: Question, total: QuestionAnswer.Total) {
    if (total.count == 0) {
        Nothing()
        return
    }
    if (question.kind == QuestionKind.COUNT) {
        Large(countText(total.count))
        // Income, expenses and transfers together are no amount that means something
        if (question.type != null) Line(formatMoney(total.amount, total.unit))
    } else {
        Large(formatMoney(total.amount, total.unit))
        Line(countText(total.count))
    }
    WithoutRateNote(total.withoutRate)
}

@Composable
private fun AverageAnswer(question: Question, answer: QuestionAnswer.Average) {
    val amount = answer.amount
    if (amount == null) {
        Nothing()
        return
    }
    val perStep = question.per?.let { stringResource(it.labelRes) }.orEmpty()
    Large(stringResource(R.string.ask_about, formatMoney(amount, answer.total.unit)))
    Line(perStep)
    val total = formatMoney(answer.total.amount, answer.total.unit)
    Line(answer.period?.let { stringResource(R.string.ask_average_from, total, periodText(it)) } ?: total)
    WithoutRateNote(answer.total.withoutRate)
}

@Composable
private fun BiggestAnswer(answer: QuestionAnswer.Biggest, things: AskedThings) {
    val entry = answer.entry
    if (entry == null) {
        Nothing()
    } else {
        val transaction = entry.transaction
        Large(formatMoney(entry.amount, entry.unit))
        val name = transaction.userDescription.ifEmpty { categoryDisplayName(transaction.categoryId, things.categories.find { it.id == transaction.categoryId }?.name) }
        Text(text = name, style = MaterialTheme.typography.titleMedium)
        Line(formatDate(transaction.timestamp))
        if (entry.unit != entry.defaultUnit) Line(stringResource(R.string.ask_about, formatMoney(entry.inDefault, entry.defaultUnit)))
    }
    WithoutRateNote(answer.withoutRate)
}

@Composable
private fun BalanceAnswer(answer: QuestionAnswer.Balance) {
    Large(formatMoney(answer.amount, answer.unit))
    WithoutRateNote(answer.withoutRate)
    if (answer.notCounted.isNotEmpty()) Line(stringResource(R.string.ask_not_counted, formatList(answer.notCounted)))
}

@Composable
private fun PersonAnswer(answer: QuestionAnswer.OpenWithPerson) {
    if (answer.balances.isEmpty()) {
        Text(stringResource(R.string.person_nothing_open), style = MaterialTheme.typography.titleMedium)
        return
    }
    answer.balances.forEach { balance ->
        val unit = answer.units[balance.currency] ?: MoneyUnit.ofCode(balance.currency)
        if (balance.owedToUser.signum() > 0) {
            Line(stringResource(R.string.ask_owed_to_you))
            Large(formatMoney(balance.owedToUser, unit))
        }
        if (balance.owedByUser.signum() > 0) {
            Line(stringResource(R.string.ask_owed_by_you))
            Large(formatMoney(balance.owedByUser, unit))
        }
    }
}

@Composable
private fun BudgetAnswer(answer: QuestionAnswer.BudgetsLeft) {
    if (answer.budgets.isEmpty()) {
        Text(stringResource(R.string.ask_no_budget), style = MaterialTheme.typography.titleMedium)
        return
    }
    answer.budgets.forEach { status ->
        val unit = answer.unit
        Large(
            if (status.isOver) {
                stringResource(R.string.budget_over, formatMoney(status.remaining.negate(), unit))
            } else {
                stringResource(R.string.budget_left, formatMoney(status.remaining, unit))
            }
        )
        Line(stringResource(R.string.budget_spent_of, formatMoney(status.spent, unit), formatMoney(status.limit, unit)))
        Line(formatPeriod(LocalContext.current, status.start, status.end))
    }
    WithoutRateNote(answer.withoutRate)
}

@Composable
private fun ComparisonAnswer(question: Question, answer: QuestionAnswer.Comparison) {
    val unit = answer.later.unit
    // While a period still goes on, only the same days of both can be compared
    val later = answer.laterSoFar ?: answer.later
    val earlier = answer.earlierSoFar ?: answer.earlier
    Large(differenceText(later.amount - earlier.amount, unit))
    if (answer.laterSoFar != null) Line(stringResource(R.string.ask_same_days, formatMoney(later.amount, unit), formatMoney(earlier.amount, unit)))
    listOf(question.period to answer.later, question.comparedWith to answer.earlier).forEach { (period, total) ->
        if (period != null) {
            Text(
                text = stringResource(R.string.people_label_and_amount, periodText(period), formatMoney(total.amount, unit)),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
    WithoutRateNote((answer.later.withoutRate + answer.earlier.withoutRate).distinct().sorted())
}

@Composable
private fun differenceText(difference: BigDecimal, unit: MoneyUnit): String = when (difference.signum()) {
    0 -> stringResource(R.string.reports_change_same)
    1 -> stringResource(R.string.reports_change_more, formatMoney(difference, unit))
    else -> stringResource(R.string.reports_change_less, formatMoney(difference.negate(), unit))
}
