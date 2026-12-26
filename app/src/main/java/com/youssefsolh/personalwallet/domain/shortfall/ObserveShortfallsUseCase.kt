package com.youssefsolh.personalwallet.domain.shortfall

import com.youssefsolh.personalwallet.domain.left.everyDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.planned.PlannedItems
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.usecase.RuleOwner
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.isCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject

/** Where money will run short, see [ShortfallCalculator]. Looks again after every change of what it is made of, and when a new day begins. */
class ObserveShortfallsUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val categoryRepository: CategoryRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val transactionRepository: TransactionRepository,
    private val dailyWork: DailyWorkStore,
    private val plannedItems: PlannedItems = PlannedItems.NONE,
    private val ruleOwner: RuleOwner = RuleOwner.None
) {
    operator fun invoke(now: () -> Long = System::currentTimeMillis): Flow<List<Shortfall>> = outlook(now).map { it.shortfalls }.distinctUntilChanged()

    /** For whoever says that nothing is missing: an empty list can also mean that nobody knows. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun outlook(now: () -> Long = System::currentTimeMillis): Flow<ShortfallOutlook> = everyDay(now)
        .flatMapLatest { moment -> flow { emitAll(sources(moment)) } }
        .mapLatest(::withCards)
        // Categories only give names to what is found, and mostly nothing is
        .mapLatest { sources ->
            val found = ShortfallCalculator(sources).outlook()
            if (found.shortfalls.isEmpty()) found else ShortfallCalculator(withCategories(sources)).outlook()
        }
        .distinctUntilChanged()

    private suspend fun sources(moment: Long): Flow<ShortfallSources> {
        val today = LocalDays.number(moment)
        return combine(
            combine(
                walletRepository.getAllWallets(),
                currencyRepository.getAllCurrencies(),
                ruleOwner.withPlans(recurringRepository.getAll()),
                debtRepository.getAll()
            ) { wallets, currencies, rules, debts -> ShortfallSources(moment, wallets, currencies, rules = rules, debts = debts) },
            transactionRepository.search(TransactionFilter(start = LocalDays.start(ShortfallCalculator.firstDay(today)))),
            plannedItems.observe({ moment }, until = today + ShortfallCalculator.DAYS_AHEAD),
            dailyWork.times
        ) { sources, entries, items, work -> sources.copy(entries = entries, items = items, work = work) }
    }

    private suspend fun withCategories(sources: ShortfallSources): ShortfallSources =
        sources.copy(categories = categoryRepository.getAllCategoriesIncludingDeleted().first())

    /** Read anew each time, because [sources] emits after every change of a transaction. */
    private suspend fun withCards(sources: ShortfallSources): ShortfallSources = sources.copy(
        cards = sources.wallets.filter { it.isCard && it.dueDay != null }.associate { card ->
            card.id to CardBills.changesOf(card.id, transactionRepository.amounts(TransactionFilter(walletId = card.id)).first())
        }
    )
}
