package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A currency that was just deleted, with what it takes to undo that. */
data class DeletedCurrency(
    val currency: Currency,
    /** The default currency at that time, which its rate belongs to. */
    val defaultCode: String?
)

/** Deletes a currency that nothing uses. */
class DeleteCurrencyUseCase @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(code: String): Result<DeletedCurrency> = resultOf {
        transactionRunner.runInTransaction {
            val all = currencyRepository.getAllCurrencies().first()
            val currency = all.find { it.code == code }
                ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND, "$code is not there any more")
            currencyRepository.deleteCurrency(code).getOrThrow()
            DeletedCurrency(currency, all.find { it.isDefault }?.code)
        }
    }

    /**
     * Brings it back with its rate. Returns false when that is not possible any more: it has been
     * added again, or there is another default currency, for which the rate would be wrong.
     */
    suspend fun undo(deleted: DeletedCurrency): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            val all = currencyRepository.getAllCurrencies().first()
            val isPossible = all.none { it.code == deleted.currency.code } && all.find { it.isDefault }?.code == deleted.defaultCode
            if (isPossible) currencyRepository.insertCurrency(deleted.currency)
            isPossible
        }
    }
}
