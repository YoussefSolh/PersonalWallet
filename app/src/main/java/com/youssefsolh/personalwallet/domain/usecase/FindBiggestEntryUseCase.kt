package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.countedIn
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/** The largest of some transactions. */
data class BiggestEntry(
    val transaction: Transaction,
    /** In the currency it was paid in. Of one in several categories only what belongs to those that were asked for. */
    val amount: BigDecimal,
    val unit: MoneyUnit,
    /** What it is compared by. */
    val inDefault: BigDecimal,
    val defaultUnit: MoneyUnit
)

/**
 * Finds the largest of the transactions a filter finds. Several currencies are compared at today's rates, as reports convert
 * them. Those without a rate can't be compared, and are named.
 */
class FindBiggestEntryUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository
) {
    data class Found(val entry: BiggestEntry?, val withoutRate: List<String> = emptyList())

    suspend operator fun invoke(filter: TransactionFilter): Found {
        val wallets = walletRepository.getAllWallets().first().associateBy { it.id }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val default = currencies.values.firstOrNull { it.isDefault } ?: return Found(null)
        val withoutRate = sortedSetOf<String>()
        var biggest: BiggestEntry? = null
        // The newest comes first, and stays when an older one is as large
        for (transaction in transactionRepository.search(filter).first()) {
            val wallet = wallets[if (transaction.type == TransactionType.INCOME) transaction.toWalletId else transaction.fromWalletId]
            val code = wallet?.currency ?: transaction.originalCurrency
            val worth = transaction.parts.countedIn(filter.categoryIds, transaction.amount) { currencies[code]?.convert(it, default) }
            if (worth == null) {
                withoutRate += code
            } else if (biggest == null || worth > biggest.inDefault) {
                biggest = BiggestEntry(
                    transaction = transaction,
                    amount = transaction.parts.countedIn(filter.categoryIds, transaction.amount) { it } ?: transaction.amount,
                    unit = wallet?.unit ?: currencies[code]?.unit ?: MoneyUnit.ofCode(code),
                    inDefault = worth,
                    defaultUnit = default.unit
                )
            }
        }
        return Found(biggest, withoutRate.toList())
    }
}
