package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository

/**
 * Why nobody but a debt, a savings circle or a loan may change this transaction. Null for any other one, also for
 * the interest of a loan: only the database knows that it is, see [TransactionRepository.isInterestOfLoan].
 */
val Transaction.belongsElsewhere: DomainError?
    get() = when (categoryId) {
        in SystemCategories.personDebtIds -> DomainError.TRANSACTION_BELONGS_TO_DEBT
        in SystemCategories.circleIds -> DomainError.TRANSACTION_BELONGS_TO_CIRCLE
        in SystemCategories.loanIds -> DomainError.TRANSACTION_BELONGS_TO_LOAN
        else -> null
    }

/** The debts of a shared expense have to change with it, which only [SharedExpenseUseCase] does. */
internal fun Transaction.requireNotShared() {
    if (sharedTotal != null) throw DomainException(DomainError.EXPENSE_IS_SHARED, "Its debts have to change with it")
}

internal suspend fun Transaction.requireNotElsewhere(repository: TransactionRepository) {
    val reason = belongsElsewhere ?: DomainError.TRANSACTION_BELONGS_TO_LOAN.takeIf { type == TransactionType.EXPENSE && repository.isInterestOfLoan(id) }
    reason?.let { throw DomainException(it, "Change it where it was made") }
}
