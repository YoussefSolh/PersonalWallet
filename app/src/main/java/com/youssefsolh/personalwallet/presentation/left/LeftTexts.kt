package com.youssefsolh.personalwallet.presentation.left

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.BudgetReserve
import com.youssefsolh.personalwallet.domain.left.CountedWallet
import com.youssefsolh.personalwallet.domain.left.LeftOverview
import com.youssefsolh.personalwallet.domain.left.LeftUntilPayDay
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.left.PossiblePay
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.home.dayLabel
import com.youssefsolh.personalwallet.presentation.home.formatDay
import com.youssefsolh.personalwallet.presentation.planning.budgetName
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.planning.entryName
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

/** A day by its number: "Tue, Mar 24". */
internal fun dayText(day: Long, today: Long): String = formatDay(LocalDays.start(day), LocalDays.start(today))

/** Until when the money has to be enough, and how much that is a day. */
@Composable
internal fun untilText(left: LeftUntilPayDay): String {
    val lastDay = dayText(left.lastDay, left.today)
    val perDay = left.perDay
    return when {
        left.isPayDue -> stringResource(R.string.left_pay_due)
        left.amount.signum() < 0 -> stringResource(R.string.left_missing_until, lastDay)
        left.days == 1 -> stringResource(R.string.left_today)
        perDay != null ->
            // The scale of the rounded amount says how many decimals it has
            stringResource(R.string.left_until_per_day, lastDay, formatMoney(perDay, left.unit.copy(decimals = perDay.scale())))
        else -> stringResource(R.string.left_until, lastDay)
    }
}

/** How the user knows their pay day: "Salary", "Day 25 of the month". */
@Composable
internal fun payDayText(overview: LeftOverview): String = when (val payDay = overview.payDay) {
    null -> stringResource(R.string.left_pay_day_choose)
    PayDay.MonthStart -> stringResource(R.string.left_pay_day_month_start)
    is PayDay.DayOfMonth -> stringResource(R.string.month_start_day, payDay.day)
    is PayDay.EveryWeeks -> stringResource(if (payDay.weeks == 1) R.string.frequency_weekly else R.string.frequency_two_weeks)
    is PayDay.Income, PayDay.NextIncome -> overview.left?.payDay?.income
        ?.let { income -> overview.incomes.firstOrNull { it.rule.id == income.id }?.name?.asString() }
        ?: stringResource(R.string.left_pay_day_next_income)
}

internal val PossiblePay.name: UiText get() = ruleName(rule, category, toWallet)

internal val PlannedMoney.name: UiText
    get() = when (val source = source) {
        is PlannedMoney.Source.Rule -> ruleName(source.rule, source.category, source.toWallet)
        is PlannedMoney.Source.Entry -> entryName(source.transaction, source.category, source.toWallet)
        is PlannedMoney.Source.Debt -> UiText.Plain(source.debt.person)
        is PlannedMoney.Source.Card -> UiText.Plain(source.card.name)
        is PlannedMoney.Source.Item -> UiText.Plain(source.item.name)
    }

/** When something is planned, and how much it is when that is in another currency. */
@Composable
internal fun plannedNotes(planned: PlannedMoney, today: Long, currency: String?): List<String> {
    val first = planned.days.first()
    val day = dayLabel(LocalDays.start(first), LocalDays.start(today))
    val source = planned.source
    return listOfNotNull(
        when {
            source is PlannedMoney.Source.Debt -> stringResource(
                if (source.debt.direction == DebtDirection.BORROWED) R.string.debt_you_owe else R.string.debt_owes_you
            ) + " · " + day
            source is PlannedMoney.Source.Card -> stringResource(R.string.card_title) + " · " +
                if (source.bill == null) stringResource(R.string.card_no_due_day) else dueText(LocalDays.start(first), (first - today).toInt()).asString()
            planned.days.size > 1 ->
                pluralStringResource(R.plurals.left_times, planned.days.size, planned.days.size, dayText(first, today))
            source is PlannedMoney.Source.Rule && first <= today -> stringResource(R.string.home_upcoming_waiting, day)
            else -> day
        },
        formatMoney(planned.amount, planned.unit).takeIf { planned.currency != currency }
    )
}

@Composable
internal fun walletNotes(counted: CountedWallet, currency: String?): List<String> = when {
    counted.hasLaterEntries -> listOf(stringResource(R.string.left_without_later))
    counted.wallet.currency != currency -> listOf(formatMoney(counted.wallet.balance, counted.wallet.unit))
    else -> emptyList()
}

/** How the amount of a budget comes about, in the order in which it is worked out. */
@Composable
internal fun budgetNotes(reserve: BudgetReserve, unit: MoneyUnit): List<String> = listOfNotNull(
    stringResource(R.string.budget_spent_of, formatMoney(reserve.status.spent, unit), formatMoney(reserve.status.limit, unit)),
    if (reserve.planned.signum() > 0) {
        stringResource(R.string.left_budget_planned, formatMoney(reserve.planned, unit))
    } else {
        null
    },
    if (reserve.days < reserve.daysLeft) {
        stringResource(R.string.left_budget_days, reserve.days, reserve.daysLeft)
    } else {
        null
    },
    if (reserve.forLater.signum() > 0) {
        stringResource(R.string.left_budget_later, formatMoney(reserve.forLater, unit))
    } else {
        null
    },
    if (reserve.insideBudgets.isNotEmpty()) {
        stringResource(
            R.string.left_budget_inside,
            formatMoney(reserve.inside, unit),
            formatList(reserve.insideBudgets.map { budgetName(it).asString() })
        )
    } else {
        null
    }
)
