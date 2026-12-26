package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.CardStanding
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

/** Something that was bought with the card and is paid in instalments, as long as some are still to come. */
data class CardPurchase(
    val rule: RecurringTransaction,
    /** Null when it no longer exists. */
    val category: Category?
) {
    val toCome: BigDecimal get() = rule.amountToCome ?: BigDecimal.ZERO
}

/** Everything the page of a credit card shows. */
data class CardOverview(val card: Wallet, val standing: CardStanding, val purchases: List<CardPurchase> = emptyList()) {
    /** What instalments will still take from the card. */
    val instalmentsToCome: BigDecimal get() = purchases.fold(BigDecimal.ZERO) { sum, purchase -> sum + purchase.toCome }

    /**
     * What can still be bought. The bank holds back the whole price of a purchase in instalments, so the ones to come
     * are taken off. Below zero when the limit is exceeded, and null when the user has not said what it is.
     */
    val available: BigDecimal? get() = card.creditLimit?.let { it + card.balance - instalmentsToCome }
}

/** How a credit card stands: what is owed, its bills, and what was bought with it in instalments. */
class ObserveCardUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository
) {
    /** Follows every change. Null when there is no such card. */
    suspend operator fun invoke(cardId: String, now: () -> Long = System::currentTimeMillis): Flow<CardOverview?> = combine(
        walletRepository.getAllWallets(),
        transactionRepository.amounts(TransactionFilter(walletId = cardId)),
        recurringRepository.getAll(),
        categoryRepository.getAllCategoriesIncludingDeleted()
    ) { wallets, amounts, rules, categories ->
        wallets.firstOrNull { it.id == cardId && it.isCard }?.let { card ->
            CardOverview(
                card = card,
                standing = CardBills.of(card, CardBills.changesOf(cardId, amounts), LocalDays.number(now())),
                purchases = rules.filter { it.instalmentTotal != null && it.fromWalletId == cardId && !it.hasEnded }
                    .sortedBy { it.nextDate }
                    .map { rule -> CardPurchase(rule, categories.firstOrNull { it.id == rule.categoryId }) }
            )
        }
    }

    /** Every card with its bills as they are now. */
    suspend fun standings(now: Long): List<Pair<Wallet, CardStanding>> = observeStandings { now }.first()

    /** The same, following every change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeStandings(now: () -> Long): Flow<List<Pair<Wallet, CardStanding>>> = flow { emitAll(walletRepository.getAllWallets()) }
        .map { wallets -> wallets.filter { it.isCard } }
        .distinctUntilChanged()
        .flatMapLatest { cards ->
            if (cards.isEmpty()) return@flatMapLatest flowOf(emptyList())
            combine(cards.map { transactionRepository.amounts(TransactionFilter(walletId = it.id)) }) { amounts ->
                cards.zip(amounts) { card, own -> card to CardBills.of(card, CardBills.changesOf(card.id, own), LocalDays.number(now())) }
            }
        }
}
