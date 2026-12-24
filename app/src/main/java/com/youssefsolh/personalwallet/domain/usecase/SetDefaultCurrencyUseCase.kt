package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Makes another currency the default and re-bases every rate on it.
 *
 * Rates are stored as "units of this currency per one default unit". If the new default
 * is worth r units of the old one, every rate is divided by r, so conversions between any
 * two currencies give the same result as before. Stored transactions keep the default
 * currency they were recorded with; reports convert at current rates.
 *
 * The first default currency of a new app comes from [SetUpUseCase] or from a restored backup.
 */
class SetDefaultCurrencyUseCase @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(code: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val newDefault = currencyRepository.getCurrencyByCode(code)
                ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND, "Unknown currency $code")
            if (newDefault.isDefault) return@runInTransaction
            val factor = newDefault.exchangeRateToDefault
            if (factor <= BigDecimal.ZERO) {
                throw DomainException(DomainError.CURRENCY_HAS_NO_RATE, "$code has no exchange rate")
            }

            val now = System.currentTimeMillis()
            currencyRepository.getAllCurrencies().first().forEach { currency ->
                val rate = if (currency.code == code) {
                    BigDecimal.ONE
                } else {
                    currency.exchangeRateToDefault.divide(factor, Currency.RATE_PRECISION).stripTrailingZeros()
                }
                currencyRepository.updateCurrency(
                    currency.copy(
                        exchangeRateToDefault = rate,
                        isDefault = currency.code == code,
                        updatedAt = now
                    )
                )
            }
        }
    }
}
