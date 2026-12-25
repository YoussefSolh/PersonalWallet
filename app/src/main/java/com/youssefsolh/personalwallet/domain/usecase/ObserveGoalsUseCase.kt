package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.GoalPlanner
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.isOpenGoal
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

/** All savings goals: for their own list, and for what Home and the Planning tab show of them. */
data class GoalsOverview(
    /** What can still be saved for: the nearest date first, then those without a date, then those that are reached. */
    val open: List<SavingsGoal> = emptyList(),
    /** Closed by the user, the latest one first. */
    val finished: List<SavingsGoal> = emptyList(),
    /** What is in the open goals, in the default currency. The total balance contains it. */
    val putAside: BigDecimal = BigDecimal.ZERO,
    /** Open goals that are not in [putAside], because their currency has no exchange rate. */
    val leftOut: List<SavingsGoal> = emptyList(),
    val defaultCurrency: Currency? = null
) {
    val isEmpty: Boolean get() = open.isEmpty() && finished.isEmpty()

    /** True when [putAside] adds up amounts of other currencies too. */
    val isConverted: Boolean get() = open.any { it.wallet.currency != defaultCurrency?.code }

    fun find(id: String): SavingsGoal? = open.firstOrNull { it.id == id } ?: finished.firstOrNull { it.id == id }
}

/** Reads the savings goals with their progress, and again after every change. Can be collected on the main thread. */
class ObserveGoalsUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val transactionRepository: TransactionRepository,
    private val currencyRepository: CurrencyRepository,
    private val getPeriods: GetPeriodsUseCase,
    // Tests can do without one, because they have no screen that would stand still
    @Background private val background: CoroutineDispatcher = Dispatchers.Unconfined
) {
    /** The plans need the history of each goal. Who only asks how much is there does without them. */
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(withPlans: Boolean = true, now: () -> Long = System::currentTimeMillis): Flow<GoalsOverview> = flow {
        emitAll(
            combine(
                walletRepository.getAllWallets(), currencyRepository.getAllCurrencies(), getPeriods.observe()
            ) { wallets, currencies, periods ->
                Triple(wallets.filter { it.isGoal }, currencies, periods)
            }.flatMapLatest { (goals, currencies, periods) ->
                (if (withPlans) histories(goals) else flowOf(emptyMap())).map { overview(goals, it, currencies, periods, now()) }
            }
        )
    }.flowOn(background)

    /** Only the plans need the history, so only of goals that have a date. */
    private suspend fun histories(goals: List<Wallet>): Flow<Map<String, List<Transaction>>> {
        val planned = goals.filter { it.goalDate != null && it.isOpenGoal }
        if (planned.isEmpty()) return flowOf(emptyMap())
        val each = planned.map { goal -> transactionRepository.getTransactionsByWallet(goal.id).map { goal.id to it } }
        return combine(each) { it.toMap() }
    }

    private fun overview(
        goals: List<Wallet>,
        histories: Map<String, List<Transaction>>,
        currencies: List<Currency>,
        periods: Periods,
        now: Long
    ): GoalsOverview {
        val (open, finished) = goals.partition { it.isOpenGoal }
        val default = currencies.firstOrNull { it.isDefault }
        val total = TotalBalance.of(open, currencies, default)
        return GoalsOverview(
            open = open.map { progress(it, histories[it.id].orEmpty(), periods, now) }
                .sortedWith(compareBy({ it.isReached }, { it.wallet.goalDate ?: Long.MAX_VALUE }, { it.wallet.createdAt })),
            finished = finished.sortedByDescending { it.updatedAt }.map { SavingsGoal(it) },
            putAside = total.amount,
            leftOut = total.leftOut.map { SavingsGoal(it) },
            defaultCurrency = default
        )
    }

    private fun progress(goal: Wallet, history: List<Transaction>, periods: Periods, now: Long): SavingsGoal {
        val date = goal.goalDate
        return SavingsGoal(goal, GoalPlanner.plan(goal, history, now, periods)).let {
            it.copy(isOverdue = date != null && date < now && it.missing.signum() > 0)
        }
    }
}
