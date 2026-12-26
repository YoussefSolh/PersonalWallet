package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** A debit card with what was paid with it this month, in the currency of its account. */
data class CardOfAccount(val card: DebitCard, val spent: BigDecimal, val month: ReportBuckets.Range)

/**
 * The debit cards of an account. What was spent counts as in the reports: money taken out is only moved, and what
 * comes back is an income.
 */
class ObserveAccountCardsUseCase @Inject constructor(
    private val debitCards: DebitCardsUseCase,
    private val transactionRepository: TransactionRepository,
    private val getPeriods: GetPeriodsUseCase
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend operator fun invoke(walletId: String, now: () -> Long = System::currentTimeMillis): Flow<List<CardOfAccount>> =
        combine(debitCards.observe(), getPeriods.observe()) { cards, periods -> cards.filter { it.walletId == walletId } to periods.month(now()) }
            .flatMapLatest { (cards, month) ->
                if (cards.isEmpty()) flowOf(emptyList()) else combine(cards.map { spentWith(it, month) }) { it.toList() }
            }

    private suspend fun spentWith(card: DebitCard, month: ReportBuckets.Range): Flow<CardOfAccount> =
        transactionRepository.amounts(filterOf(card, month)).map { amounts ->
            CardOfAccount(card, amounts.fold(BigDecimal.ZERO) { sum, it -> sum + it.amount }, month)
        }

    private fun filterOf(card: DebitCard, month: ReportBuckets.Range) = TransactionFilter(
        type = TransactionType.EXPENSE, debitCardId = card.id, start = month.start, end = month.end, onlyInReports = true
    )
}
