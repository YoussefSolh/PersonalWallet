package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.left.everyDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** The subscriptions and what they cost. Follows every change, and looks again when a new day begins. */
class ObserveSubscriptionsUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val hints: SubscriptionHints
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(now: () -> Long = System::currentTimeMillis): Flow<Subscriptions> = everyDay(now)
        .flatMapLatest { moment -> flow { emitAll(at(moment)) } }
        .distinctUntilChanged()

    private suspend fun at(moment: Long): Flow<Subscriptions> = combine(
        combine(
            currencyRepository.getAllCurrencies(),
            categoryRepository.getAllCategoriesIncludingDeleted(),
            walletRepository.getAllWallets()
        ) { currencies, categories, wallets -> SubscriptionList(moment, currencies, categories, wallets) },
        recurringRepository.getAll(),
        hints.declined,
        // Last month's payment, when this one's has not come yet
        transactionRepository.search(
            TransactionFilter(type = TransactionType.EXPENSE, start = LocalDays.start(LocalDays.number(moment) - LOOKS_BACK))
        )
    ) { list, rules, declined, entries -> list.of(rules, declined, entries) }

    private companion object {
        const val LOOKS_BACK = 35L
    }
}
