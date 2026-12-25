package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.isStorable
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
 * Where a rate is from goes with it. The rate between the old and the new default is the same one
 * seen from the other side, so if the user has typed it, no update from the internet replaces it
 * now either. A rate counts as fetched only while both rates it comes from were.
 *
 * Nothing changes when one of the new rates would be too large or too small to store, which
 * takes a rate that was typed wrong.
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
            val fetched = newDefault.onlineSince
            currencyRepository.getAllCurrencies().first()
                .map { currency ->
                    when {
                        currency.code == code -> currency.copy(
                            exchangeRateToDefault = BigDecimal.ONE,
                            isDefault = true,
                            isManualRate = false,
                            lastRateUpdate = null
                        )

                        currency.isDefault -> currency.copy(
                            exchangeRateToDefault = rebase(currency, factor),
                            isDefault = false,
                            isManualRate = newDefault.isManualRate,
                            lastRateUpdate = fetched
                        )

                        else -> currency.copy(
                            exchangeRateToDefault = rebase(currency, factor),
                            lastRateUpdate = currency.onlineSince?.let { own -> fetched?.let { minOf(own, it) } }
                        )
                    }
                }
                .forEach { currencyRepository.updateCurrency(it.copy(updatedAt = now)) }
        }
    }

    private fun rebase(currency: Currency, factor: BigDecimal): BigDecimal {
        val rate = currency.exchangeRateToDefault.divide(factor, Currency.RATE_PRECISION).stripTrailingZeros()
        if (!rate.isStorable()) {
            throw DomainException(DomainError.RATES_OUT_OF_RANGE, "The rate of ${currency.code} would be out of range")
        }
        return rate
    }
}
