package com.youssefsolh.personalwallet.presentation.alerts

import android.icu.util.Calendar
import android.icu.util.TimeZone
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.util.CardExpiry
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardRoute
import com.youssefsolh.personalwallet.presentation.accounts.enterInterest
import com.youssefsolh.personalwallet.presentation.circles.CircleRoute
import com.youssefsolh.personalwallet.presentation.circles.titleOf
import com.youssefsolh.personalwallet.presentation.home.transactionsOf
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditRecurringRoute
import com.youssefsolh.personalwallet.presentation.navigation.PersonDebtRoute
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.presentation.planning.budgetName
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsRoute
import com.youssefsolh.personalwallet.presentation.shortfall.shortfallLines
import com.youssefsolh.personalwallet.presentation.shortfall.shortfallTitle
import com.youssefsolh.personalwallet.presentation.subscriptions.trialText
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.util.Locale

/** When the bill of a card is due. As long as nobody has entered the day, that is said, and not that nothing is due. */
fun cardDueText(bill: Reminder.CardBill, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): UiText {
    val date = bill.date
    val daysLeft = bill.daysLeft
    return if (date == null || daysLeft == null) uiText(R.string.alerts_due_unknown) else dueText(date, daysLeft, locale)
}

/** What else is worth knowing about the bill of a card before it is paid. */
fun cardHints(bill: Reminder.CardBill): List<Int> {
    val date = bill.date ?: return emptyList()
    val daysLeft = bill.daysLeft ?: return emptyList()
    return listOfNotNull(
        R.string.alerts_rest.takeIf { bill.isRest },
        // The amount is only as right as what was written down, and there is still time to compare
        R.string.alerts_check_bank.takeIf { daysLeft > 0 && !bill.isRest },
        R.string.alerts_weekend.takeIf { daysLeft >= 0 && isWeekend(LocalDays.number(date)) }
    )
}

/** Whether nobody works on that day where the phone is from. It is not Saturday and Sunday everywhere. */
internal fun isWeekend(day: Long, region: Locale = Locale.getDefault(Locale.Category.FORMAT)): Boolean {
    // The numbers of days are counted in this time zone
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), region)
    calendar.timeInMillis = day * LocalDays.DAY_MILLIS
    return calendar.isWeekend
}

val Alert.title: UiText
    get() = when (val subject = subject) {
        is Alert.Subject.CardBill -> with(subject.bill) { uiText(R.string.notify_card_bill, card.name, UiText.Money(amount, card.unit)) }
        is Alert.Subject.Bill -> with(subject.entry) { uiText(R.string.notice_bill_title, ruleName(rule, category, toWallet)) }
        is Alert.Subject.Debt -> with(subject.debt) {
            uiText(
                if (debt.direction == DebtDirection.LENT) R.string.notify_debt_lent else R.string.notify_debt_borrowed,
                debt.person,
                UiText.Money(remaining, subject.unit)
            )
        }
        is Alert.Subject.Circle -> titleOf(subject.book, subject.news, UiText.Money(subject.news.amount, subject.unit))
        is Alert.Subject.Budget -> uiText(
            if (subject.status.isOver) R.string.alerts_budget_over else R.string.alerts_budget_close, budgetName(subject.status)
        )
        is Alert.Subject.LowBalance -> UiText.Plain(subject.account.name)
        is Alert.Subject.RunsShort -> shortfallTitle(subject.shortfall)
        is Alert.Subject.Trial -> uiText(R.string.subs_trial_ends, ruleName(subject.rule, null, null))
        is Alert.Subject.Interest -> UiText.Plain(subject.account.name)
        is Alert.Subject.CardExpiry -> UiText.Plain(subject.card.name)
        is Alert.Subject.Backup -> when (val warning = subject.warning) {
            BackupWarning.None, BackupWarning.DamagedFile -> uiText(R.string.notice_backup_none_title)
            is BackupWarning.Old -> uiText(R.string.notice_backup_old_title, formatDate(warning.madeAt))
            is BackupWarning.NotWorking -> uiText(R.string.notice_backup_not_working_title)
        }
    }

/** What there is to say below the title. */
fun Alert.lines(today: Long): List<UiText> = when (val subject = subject) {
    is Alert.Subject.CardBill -> listOf(cardDueText(subject.bill)) + cardHints(subject.bill).map { uiText(it) }
    is Alert.Subject.Bill -> with(subject.entry) {
        val unit = (fromWallet ?: toWallet)?.unit ?: MoneyUnit(symbol = "")
        listOf(dueText(date, (LocalDays.number(date) - LocalDays.number(today)).toInt()), UiText.Money(rule.nextAmount, unit))
    }
    is Alert.Subject.Debt -> listOf(dueText(subject.date, subject.daysLeft))
    is Alert.Subject.Circle -> listOf(dueText(LocalDays.start(subject.news.day), subject.daysLeft))
    is Alert.Subject.Budget -> with(subject.status) {
        listOf(
            uiText(if (isOver) R.string.budget_over else R.string.budget_left, UiText.Money(remaining.abs(), subject.unit)),
            uiText(R.string.budget_spent_of, UiText.Money(spent, subject.unit), UiText.Money(limit, subject.unit))
        )
    }
    is Alert.Subject.LowBalance -> with(subject.account) {
        listOf(
            uiText(R.string.wallet_balance_value, UiText.Money(balance, unit)),
            uiText(R.string.low_balance_note, UiText.Money(lowBalance ?: balance, unit))
        )
    }
    is Alert.Subject.RunsShort -> shortfallLines(subject.shortfall) + listOfNotNull(uiText(R.string.short_doubtful).takeIf { subject.shortfall.isDoubtful })
    is Alert.Subject.Trial -> listOf(trialText(subject.lastDay, UiText.Money(subject.rule.nextAmount, subject.unit)))
    is Alert.Subject.Interest -> listOf(
        uiText(R.string.interest_due, formatDate(LocalDays.start(subject.toEnter.day))),
        uiText(R.string.interest_about, UiText.Money(subject.toEnter.amount, subject.account.unit))
    )
    is Alert.Subject.CardExpiry -> listOf(
        uiText(
            if (subject.isOver) R.string.debit_card_expired else R.string.debit_card_expires,
            CardExpiry.toText(subject.card.expiry ?: 0)
        )
    )
    is Alert.Subject.Backup -> listOf(
        uiText(
            when (subject.warning) {
                BackupWarning.None, BackupWarning.DamagedFile -> R.string.backup_health_none_text
                is BackupWarning.Old -> R.string.notice_backup_old_text
                is BackupWarning.NotWorking -> R.string.alerts_backup_look
            }
        )
    )
}

/** Where a tap on it leads. */
val Alert.destination: Any
    get() = when (val subject = subject) {
        is Alert.Subject.CardBill -> WalletDetailRoute(subject.bill.card.id)
        is Alert.Subject.Bill -> BillRoute(subject.entry.rule.id)
        is Alert.Subject.Debt -> PersonDebtRoute(subject.debt.debt.id)
        is Alert.Subject.Circle -> CircleRoute(subject.book.circle.id)
        is Alert.Subject.Budget -> transactionsOf(subject.status)
        is Alert.Subject.LowBalance -> WalletDetailRoute(subject.account.id)
        is Alert.Subject.RunsShort -> ShortfallsRoute
        is Alert.Subject.Trial -> EditRecurringRoute(subject.rule.id)
        is Alert.Subject.Interest -> enterInterest(subject.account.id, subject.toEnter)
        is Alert.Subject.CardExpiry -> DebitCardRoute(subject.card.id)
        is Alert.Subject.Backup -> BackupRoute
    }
