package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.circles.newsOn
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.lastDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject

/** The bills of credit cards, on the days of their plans. */
class CardBillAlerts @Inject constructor(private val cardReminders: CardRemindersUseCase) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = cardReminders.observe(now).map { bills ->
        bills.map { Alert(it.key, it.day, Alert.Subject.CardBill(it.bill)) }
    }
}

/** Bills and recurring transactions whose day has come, until they are answered. */
class BillAlerts @Inject constructor(private val getUpcoming: GetUpcomingUseCase) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = getUpcoming.observe(days = 0, now = now).map { entries ->
        entries.filter { it.isWaiting }.map { entry ->
            Alert("bill/${entry.rule.id}/${entry.rule.nextIndex}", LocalDays.number(entry.date), Alert.Subject.Bill(entry))
        }
    }
}

/** Debts with people from the due date on, and before it if the user wants to hear of them in advance. */
class DebtAlerts @Inject constructor(
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val settings: ReminderStore
) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow {
        emitAll(
            combine(debtRepository.getAll(), currencyRepository.getAllCurrencies(), settings.settings) { debts, currencies, settings ->
                val today = LocalDays.number(now())
                val units = currencies.associate { it.code to it.unit }
                debts.mapNotNull { alert(it, units[it.debt.currency] ?: MoneyUnit.ofCode(it.debt.currency), today, settings.daysBefore) }
            }
        )
    }

    private fun alert(item: PersonDebtWithPayments, unit: MoneyUnit, today: Long, daysBefore: Int): Alert? {
        val date = item.debt.dueDate?.takeUnless { item.isSettled } ?: return null
        val due = LocalDays.number(date)
        val day = listOf(due - daysBefore, due, due + 1).filter { it <= today }.maxOrNull() ?: return null
        return Alert("debt/${item.debt.id}/$day", day, Alert.Subject.Debt(item, unit, date, daysLeft = (due - today).toInt()))
    }
}

/** Payments into savings circles, the user's turn, and for an organiser who has not paid, until all of it is done. */
class CircleAlerts @Inject constructor(
    private val circleRepository: CircleRepository,
    private val currencyRepository: CurrencyRepository,
    private val settings: ReminderStore
) : AlertSource {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(now: () -> Long): Flow<List<Alert>> = circleRepository.observeAll().flatMapLatest { circles ->
        if (circles.isEmpty()) return@flatMapLatest flowOf(emptyList())
        combine(currencyRepository.getAllCurrencies(), settings.settings) { currencies, settings ->
            val today = LocalDays.number(now())
            val units = currencies.associate { it.code to it.unit }
            circles.map { it.book() }.flatMap { book ->
                val unit = units[book.circle.currency] ?: MoneyUnit.ofCode(book.circle.currency)
                book.newsOn(today, settings.daysBefore).map { alert(Alert.Subject.Circle(book, it, unit, (it.day - today).toInt()), today, settings.daysBefore) }
            }
        }
    }

    private fun alert(subject: Alert.Subject.Circle, today: Long, daysBefore: Int): Alert {
        val news = subject.news
        // As the notifications: a payment is told of in advance, on its day and once more on the next one
        val days = when (news.kind) {
            CircleNews.Kind.PAY_IN -> listOf(news.day - daysBefore, news.day, news.day + 1)
            CircleNews.Kind.GET_POT -> listOf(news.day)
            CircleNews.Kind.LIST -> listOf(news.day + 1)
        }
        val day = days.filter { it <= today }.maxOrNull() ?: today
        return Alert("circle/${subject.book.circle.id}/${news.kind}/${news.round}/$day", day, subject)
    }
}

/** Budgets that are nearly used up, and once more when they are overspent. */
class BudgetAlerts @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val walletRepository: WalletRepository,
    private val getTightBudgets: GetTightBudgetsUseCase
) : AlertSource {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow {
        // Nothing can be spent without changing a wallet
        emitAll(combine(budgetRepository.getBudgets(), walletRepository.getAllWallets()) { budgets, _ -> budgets.isNotEmpty() })
    }.mapLatest { hasAny ->
        if (!hasAny) return@mapLatest emptyList()
        val moment = now()
        val tight = getTightBudgets(moment).getOrThrow()
        tight.budgets.map { status ->
            Alert(
                key = "budget/${status.budget.id}/${LocalDays.number(status.start)}/${if (status.isOver) "over" else "close"}",
                day = LocalDays.number(moment),
                subject = Alert.Subject.Budget(status, tight.unit)
            )
        }
    }
}

/** Accounts with less in them than the user wants to have there. */
class LowBalanceAlerts @Inject constructor(private val observeLowBalances: ObserveLowBalancesUseCase) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow { emitAll(observeLowBalances()) }.map { accounts ->
        accounts.map { Alert(keyOf(it.id), LocalDays.number(now()), Alert.Subject.LowBalance(it)) }
    }

    companion object {
        fun keyOf(accountId: String) = "low/$accountId"
    }
}

/** Interest that a savings account should have got, until it is entered. */
class InterestAlerts @Inject constructor(private val observeInterest: ObserveInterestUseCase) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow { emitAll(observeInterest.all(now)) }.map { all ->
        all.mapNotNull { (account, outlook) ->
            outlook.toEnter?.let { Alert("interest/${account.id}/${it.day}", it.day, Alert.Subject.Interest(account, it)) }
        }
    }
}

/** Debit cards in their last days, and once more when they can't be used any more. */
class CardExpiryAlerts @Inject constructor(private val debitCards: DebitCardsUseCase) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow { emitAll(debitCards.observe()) }.map { cards ->
        val today = LocalDays.number(now())
        cards.filter { it.isActive }.mapNotNull { card ->
            val lastDay = card.lastDay ?: return@mapNotNull null
            val day = listOf(lastDay - DAYS_AHEAD, lastDay + 1).lastOrNull { it <= today } ?: return@mapNotNull null
            Alert("expiry/${card.id}/$day", day, Alert.Subject.CardExpiry(card, isOver = lastDay < today))
        }
    }

    private companion object {
        /** Enough for the bank to send a new one. */
        const val DAYS_AHEAD = 30
    }
}
