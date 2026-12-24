package com.youssefsolh.personalwallet.domain.usecase

import javax.inject.Inject

/** Only the budgets that are close to their limit or over it, the most used-up first. */
class GetTightBudgetsUseCase @Inject constructor(private val getBudgetStatus: GetBudgetStatusUseCase) {

    suspend operator fun invoke(now: Long): Result<GetBudgetStatusUseCase.Budgets> =
        getBudgetStatus(now).map { all -> all.copy(budgets = all.budgets.filter { it.isCloseToLimit }) }
}
