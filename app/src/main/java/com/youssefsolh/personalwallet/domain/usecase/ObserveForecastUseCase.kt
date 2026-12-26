package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.left.everyDay
import com.youssefsolh.personalwallet.domain.model.Forecast
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.planned.PlannedItems
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.ForecastSettings
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.ForecastCalculator
import com.youssefsolh.personalwallet.domain.util.ForecastSources
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest

/** The next twelve months. Works them out again after every change of what they are made of, and when a new day begins. */
class ObserveForecastUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val transactionRepository: TransactionRepository,
    private val getPeriods: GetPeriodsUseCase,
    private val settings: ForecastSettings,
    private val plannedItems: PlannedItems = PlannedItems.NONE,
    private val ruleOwner: RuleOwner = RuleOwner.None
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(now: () -> Long = System::currentTimeMillis): Flow<Forecast> = everyDay(now)
        .flatMapLatest { moment -> flow { emitAll(sources(moment)) } }
        // The past belongs to the same moment: the search below emits after every change of a transaction
        .mapLatest { ForecastCalculator(withPast(it)).forecast() }
        .distinctUntilChanged()

    private suspend fun sources(moment: Long): Flow<ForecastSources> = combine(
        combine(
            walletRepository.getAllWallets(),
            currencyRepository.getAllCurrencies(),
            ruleOwner.withPlans(recurringRepository.getAll()),
            debtRepository.getAll()
        ) { wallets, currencies, rules, debts -> ForecastSources(moment, Periods(), wallets, currencies, rules, debts) },
        transactionRepository.search(TransactionFilter(start = LocalDays.start(LocalDays.number(moment) + 1))),
        getPeriods.observe(),
        settings.isEstimateCounted,
        plannedItems.observe({ moment }, until = LocalDays.number(moment) + LONGEST)
    ) { sources, later, periods, isCounted, items -> sources.copy(later = later, periods = periods, isEstimateCounted = isCounted, items = items) }

    private suspend fun withPast(sources: ForecastSources): ForecastSources {
        val months = ForecastCalculator.pastMonths(sources.now, sources.periods)
        val spent = TransactionFilter(
            type = TransactionType.EXPENSE, start = months.first().start, end = months.last().end, onlyInReports = true
        )
        val earlier = TransactionFilter(end = months.first().start - 1)
        return sources.copy(
            spent = transactionRepository.search(spent).first(),
            hasEarlier = transactionRepository.search(earlier, limit = 1).first().isNotEmpty()
        )
    }

    private companion object {
        /** The rest of a month and twelve more. */
        const val LONGEST = 13 * 31L
    }
}
