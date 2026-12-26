package com.youssefsolh.personalwallet.domain.loans

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** A loan with everything its lines show. */
data class LoanOverview(
    val standing: LoanStanding,
    val unit: MoneyUnit,
    /** What it is paid from. Null when it is not, or when that was deleted. */
    val wallet: Wallet?
) {
    val id: String get() = standing.loan.id
}

/** All loans: first what is due next, then those that are paid off. */
class ObserveLoansUseCase @Inject constructor(
    private val loans: LoanRepository,
    private val recurringRepository: RecurringTransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val walletRepository: WalletRepository
) {
    operator fun invoke(): Flow<List<LoanOverview>> = flow {
        emitAll(
            combine(
                loans.observeAll(), recurringRepository.getAll(), currencyRepository.getAllCurrencies(), walletRepository.getAllWallets()
            ) { items, rules, currencies, wallets ->
                val rulesById = rules.associateBy { it.id }
                val units = currencies.associate { it.code to it.unit }
                items.map { item ->
                    val unit = units[item.loan.currency] ?: MoneyUnit.ofCode(item.loan.currency)
                    LoanOverview(
                        standing = LoanStanding.of(item, item.loan.recurringId?.let { rulesById[it] }, unit.decimals),
                        unit = unit,
                        wallet = wallets.find { it.id == item.loan.walletId }
                    )
                }.sortedWith(compareBy({ it.standing.isPaidOff }, { it.standing.next?.day ?: 0 }, { it.standing.loan.createdAt }))
            }
        )
    }
}
