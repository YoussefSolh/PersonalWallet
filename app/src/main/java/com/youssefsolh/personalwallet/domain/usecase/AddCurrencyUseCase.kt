package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Adds a currency to the app. The first one becomes the default, which the rates of all the
 * others are counted from; it needs no rate itself.
 */
class AddCurrencyUseCase @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(currency: Currency): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            if (currencyRepository.getCurrencyByCode(currency.code) != null) {
                throw DomainException(DomainError.CURRENCY_ALREADY_EXISTS, "${currency.code} is in the app already")
            }
            val isFirst = currencyRepository.getDefaultCurrencySync() == null
            currencyRepository.insertCurrency(
                if (isFirst) {
                    currency.copy(
                        isDefault = true, exchangeRateToDefault = BigDecimal.ONE, isManualRate = false, lastRateUpdate = null,
                        secondRate = null, usesSecondRate = false
                    )
                } else {
                    currency.copy(isDefault = false)
                }
            )
        }
    }
}
