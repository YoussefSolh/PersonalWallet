package com.youssefsolh.personalwallet.domain.left

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.planned.PlannedItems
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.CardChange
import com.youssefsolh.personalwallet.domain.usecase.RuleOwner
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.isCard
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest

/** What Home and the page behind it show. */
data class LeftOverview(
    /** The number of the day, see [LocalDays]. */
    val today: Long = 0L,
    /** Null as long as nobody knows when pay day is. */
    val left: LeftUntilPayDay? = null,
    /** How pay day is found: as the user has said, or by the day their month starts on. Null when neither is known. */
    val payDay: PayDay? = null,
    /** The recurring incomes that could be the pay, the next one first. */
    val incomes: List<PossiblePay> = emptyList(),
    /** The day the user's month starts on, from 1 to 31. */
    val monthStartDay: Int = 1,
    /** The user has not sent it away from Home. */
    val isOnHome: Boolean = true,
    /** Something is planned before pay day, or there are budgets. Otherwise the balance says it all. */
    val hasPlans: Boolean = false
) {
    /** Home shows the number, or asks for the pay day when it is not known. */
    val isCardShown: Boolean get() = isOnHome && hasPlans && (left == null || left.wallets.isNotEmpty())
}

/** A recurring income with its next date. */
data class PossiblePay(val rule: RecurringTransaction, val category: Category?, val toWallet: Wallet?, val day: Long)

/**
 * What is left until pay day. Works it out again after every change of what it is made of, and
 * when a new day begins.
 */
class ObserveLeftUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val categoryRepository: CategoryRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val budgetRepository: BudgetRepository,
    private val transactionRepository: TransactionRepository,
    private val getBudgetStatus: GetBudgetStatusUseCase,
    private val getPeriods: GetPeriodsUseCase,
    private val periodSettings: PeriodSettings,
    private val payDaySettings: PayDaySettings,
    private val plannedItems: PlannedItems = PlannedItems.NONE,
    private val ruleOwner: RuleOwner = RuleOwner.None
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(now: () -> Long = System::currentTimeMillis): Flow<LeftOverview> = everyDay(now)
        .flatMapLatest { moment -> flow { emitAll(combine(records(moment), choices(), ::Pair)) } }
        .mapLatest { (records, choices) -> overview(records, choices, now()) }
        .distinctUntilChanged()

    private data class Records(
        val wallets: List<Wallet>,
        val currencies: List<Currency>,
        val categories: List<Category>,
        val rules: List<RecurringTransaction>,
        val debts: List<PersonDebtWithPayments>,
        val later: List<Transaction> = emptyList(),
        val items: List<PlannedItem> = emptyList()
    )

    private class Choices(val payDay: PayDay?, val isMonthStartDayChosen: Boolean, val isOnHome: Boolean)

    private suspend fun records(moment: Long): Flow<Records> = combine(
        combine(
            walletRepository.getAllWallets(),
            currencyRepository.getAllCurrencies(),
            categoryRepository.getAllCategoriesIncludingDeleted(),
            ruleOwner.withPlans(recurringRepository.getAll()),
            debtRepository.getAll()
        ) { wallets, currencies, categories, rules, debts -> Records(wallets, currencies, categories, rules, debts) },
        // From tomorrow on. It also emits when any other transaction has changed, and with it a budget
        transactionRepository.search(TransactionFilter(start = LocalDays.start(LocalDays.number(moment) + 1))),
        budgetRepository.getBudgets(),
        periodSettings.monthStartDay,
        plannedItems.observe({ moment }, until = LocalDays.number(moment) + LONGEST)
    ) { records, later, _, _, items -> records.copy(later = later, items = items) }

    private fun choices(): Flow<Choices> = combine(
        payDaySettings.payDay,
        periodSettings.isMonthStartDayChosen,
        payDaySettings.isOnHome
    ) { payDay, isMonthStartDayChosen, isOnHome -> Choices(payDay, isMonthStartDayChosen, isOnHome) }

    private suspend fun overview(records: Records, choices: Choices, now: Long): LeftOverview {
        val periods = getPeriods()
        val budgets = getBudgetStatus(now).getOrThrow()
        val calculator = LeftCalculator(
            Finances(
                now = now,
                wallets = records.wallets,
                currencies = records.currencies,
                categories = records.categories,
                rules = records.rules,
                debts = records.debts,
                later = records.later,
                budgets = budgets.budgets,
                budgetsWithoutRate = budgets.withoutRate,
                items = records.items,
                cards = records.wallets.filter { it.isCard }.associate { it.id to changesOf(it) },
                periods = periods
            )
        )
        fun next(payDay: PayDay) = PayDays.next(payDay, now, periods, calculator.incomes)

        // An income that was chosen may be gone by now. Then the day the month starts on counts again, if it is known
        val (payDay, nextPayDay) = listOfNotNull(choices.payDay, PayDay.MonthStart.takeIf { choices.isMonthStartDayChosen })
            .firstNotNullOfOrNull { payDay -> next(payDay)?.let { payDay to it } }
            ?: (null to null)
        val categories = records.categories.associateBy { it.id }
        val wallets = records.wallets.associateBy { it.id }
        return LeftOverview(
            today = LocalDays.number(now),
            left = nextPayDay?.let(calculator::until),
            payDay = payDay,
            incomes = calculator.incomes.filter(PayDays::canBePay)
                .mapNotNull { rule ->
                    next(PayDay.Income(rule.id))
                        ?.let { PossiblePay(rule, categories[rule.categoryId], wallets[rule.toWalletId], it.day) }
                }
                .sortedBy { it.day },
            monthStartDay = periods.monthStartDay,
            isOnHome = choices.isOnHome,
            hasPlans = calculator.hasPlans(lastDay = nextPayDay?.let { it.day - 1 } ?: (LocalDays.number(now) + A_MONTH))
        )
    }

    /** Read anew each time, because [records] emits after every change of a transaction. */
    private suspend fun changesOf(card: Wallet): List<CardChange> =
        CardBills.changesOf(card.id, transactionRepository.amounts(TransactionFilter(walletId = card.id)).first())

    private companion object {
        /** So far ahead most people have to plan. */
        const val A_MONTH = 31L

        /** No pay day is further away: an income once a year. */
        const val LONGEST = 366L
    }
}

/** The moment it is now, and then again one whenever a new day has begun. */
internal fun everyDay(now: () -> Long): Flow<Long> = flow {
    while (true) {
        val moment = now()
        emit(moment)
        delay(LocalDays.start(LocalDays.number(moment) + 1) - now())
    }
}
