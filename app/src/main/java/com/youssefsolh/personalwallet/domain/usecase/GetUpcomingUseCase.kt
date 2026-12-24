package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** The next date of a bill or a recurring entry. */
data class UpcomingEntry(
    val rule: RecurringTransaction,
    /** Null when it no longer exists. */
    val category: Category?,
    /** Null when the rule has none, or when it was deleted. */
    val fromWallet: Wallet?,
    val toWallet: Wallet?,
    /** In the past for a bill that is still waiting. */
    val date: Long,
    /** Its day has come, and the user is asked whether to add it: a bill, or what the app can't add by itself. */
    val isWaiting: Boolean
)

/** What is due in the next days, for Home and the Planning tab. */
class GetUpcomingUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val dailyWork: DailyWorkStore
) {
    /**
     * One entry for each rule that has a date up to the end of the day in [days] days: first the
     * bills that are waiting, then what comes next. Emits again when something changes.
     */
    fun observe(days: Int = 7, now: () -> Long = System::currentTimeMillis): Flow<List<UpcomingEntry>> = flow {
        emitAll(
            combine(
                recurringRepository.getAll(),
                categoryRepository.getAllCategoriesIncludingDeleted(),
                walletRepository.getAllWallets(),
                dailyWork.times
            ) { rules, categories, wallets, work ->
                val moment = now()
                val lastDay = LocalDays.number(moment) + days
                val categoriesById = categories.associateBy { it.id }
                val walletsById = wallets.associateBy { it.id }
                rules.filter { !it.isPaused && !it.hasEnded && LocalDays.number(it.nextDate) <= lastDay }
                    .map { rule ->
                        UpcomingEntry(
                            rule = rule,
                            category = categoriesById[rule.categoryId],
                            fromWallet = rule.fromWalletId?.let { walletsById[it] },
                            toWallet = rule.toWalletId?.let { walletsById[it] },
                            date = rule.nextDate,
                            isWaiting = rule.isWaiting(moment, rule.fromWalletId?.let { walletsById[it] }, work)
                        )
                    }
                    .sortedWith(compareByDescending<UpcomingEntry> { it.isWaiting }.thenBy { it.date }.thenBy { it.rule.id })
            }
        )
    }
}
