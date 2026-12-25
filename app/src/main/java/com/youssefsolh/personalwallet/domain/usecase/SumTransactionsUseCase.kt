package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionSums
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.countedIn
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Adds up everything that a filter finds, also what a list has not read yet. The sums follow
 * every change.
 */
class SumTransactionsUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository
) {
    /**
     * In the default currency, or in the currency of the wallet when there is one in the [filter].
     * Each amount is converted by itself, as in the reports, so that both show the same number.
     * Of a transaction in several categories only the parts in those of the [filter] count.
     */
    suspend operator fun invoke(filter: TransactionFilter): Flow<TransactionSums> = combine(
        transactionRepository.amounts(filter),
        walletRepository.getAllWallets(),
        currencyRepository.getAllCurrencies()
    ) { amounts, wallets, currencies ->
        val ownWallet = filter.walletId?.let { id -> wallets.firstOrNull { it.id == id } }
        if (ownWallet != null) {
            addUp(amounts, ownWallet, filter.categoryIds)
        } else {
            addUp(amounts, wallets, currencies, filter.categoryIds)
        }
    }

    /** What [amounts] that have been read already come to in one [wallet]. */
    fun addUp(amounts: List<TransactionAmount>, wallet: Wallet, categoryIds: Set<String> = emptySet()): TransactionSums {
        fun counted(item: TransactionAmount) = item.parts.countedIn(categoryIds, item.amount) { it } ?: item.amount
        val (incoming, outgoing) = amounts.partition { it.toWalletId == wallet.id }
        return TransactionSums(
            count = amounts.size,
            moneyIn = incoming.sumFrom(wallet.unit) { it.destinationAmount ?: counted(it) },
            moneyOut = outgoing.sumFrom(wallet.unit, ::counted),
            moved = zero(wallet.unit),
            unit = wallet.unit
        )
    }

    private fun addUp(
        amounts: List<TransactionAmount>,
        wallets: List<Wallet>,
        currencies: List<Currency>,
        categoryIds: Set<String>
    ): TransactionSums {
        val currencyOfWallet = wallets.associate { it.id to it.currency }
        val byCode = currencies.associateBy { it.code }
        val default = currencies.firstOrNull { it.isDefault }
        val unit = default?.unit ?: MoneyUnit(symbol = "")
        val withoutRate = sortedSetOf<String>()

        fun sum(type: TransactionType): BigDecimal = amounts.filter { it.type == type }.sumFrom(unit) {
            val walletId = if (type == TransactionType.INCOME) it.toWalletId else it.fromWalletId
            val code = currencyOfWallet[walletId] ?: it.currency
            val converted = default?.let { target -> it.parts.countedIn(categoryIds, it.amount) { amount -> byCode[code]?.convert(amount, target) } }
            if (converted == null) withoutRate += code
            converted ?: BigDecimal.ZERO
        }
        return TransactionSums(
            count = amounts.size,
            moneyIn = sum(TransactionType.INCOME),
            moneyOut = sum(TransactionType.EXPENSE),
            moved = sum(TransactionType.TRANSFER),
            unit = unit,
            withoutRate = withoutRate.toList()
        )
    }

    private fun zero(unit: MoneyUnit): BigDecimal = BigDecimal.ZERO.setScale(unit.decimals)

    private inline fun List<TransactionAmount>.sumFrom(unit: MoneyUnit, amount: (TransactionAmount) -> BigDecimal): BigDecimal =
        fold(zero(unit)) { sum, item -> sum + amount(item) }
}
