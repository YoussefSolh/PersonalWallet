package com.youssefsolh.personalwallet.domain.worth

import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.left.everyDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow

/** What the page about everything the user has shows. */
data class WorthOverview(
    val worth: Worth,
    /** The wallets that the user leaves out of the total. */
    val notCounted: List<Wallet>
)

/** Everything the user has and owes. Works it out again after every change, and when a new day begins. */
class ObserveWorthUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val debtRepository: PersonDebtRepository,
    private val loanRepository: LoanRepository,
    private val belongingRepository: BelongingRepository,
    private val circleRepository: CircleRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(now: () -> Long = System::currentTimeMillis): Flow<WorthOverview> = everyDay(now)
        .flatMapLatest { moment -> flow { emitAll(on(LocalDays.number(moment))) } }
        .distinctUntilChanged()

    private suspend fun on(today: Long): Flow<WorthOverview> = combine(
        combine(walletRepository.getAllWallets(), transactionRepository.amounts(TransactionFilter())) { wallets, transactions ->
            wallets to walletHoldings(wallets, transactions)
        },
        combine(debtRepository.getAll(), circleRepository.observeAll()) { debts, circles -> debts.map { it.toHolding() } + circles.map { it.book().toHolding() } },
        loanRepository.observeAll(),
        belongingRepository.observeAll(),
        currencyRepository.getAllCurrencies()
    ) { (wallets, ofWallets), withOthers, loans, belongings, currencies ->
        val holdings = ofWallets + withOthers + loans.map { it.toHolding() } + belongings.map { it.toHolding(today) }
        WorthOverview(WorthCalculator.of(holdings, currencies, today), notCounted = wallets.filter { !it.isInTotal && it.balance.signum() != 0 })
    }
}
