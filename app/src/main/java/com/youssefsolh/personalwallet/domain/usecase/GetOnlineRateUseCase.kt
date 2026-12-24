package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.util.rateBetween
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Gets the rate of one currency from the internet, for a form in which the user asks for it.
 * Nothing is saved. The request does not say which currency it is about, see [ExchangeRateSource].
 */
class GetOnlineRateUseCase @Inject constructor(
    private val source: ExchangeRateSource,
    private val currencyRepository: CurrencyRepository
) {
    /** What one unit of the default currency is today in the currency [code]. */
    suspend operator fun invoke(code: String): Result<BigDecimal> = resultOf {
        val default = currencyRepository.getDefaultCurrencySync()?.code
            ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND, "There is no default currency")
        val rates = source.latestRates().getOrThrow()
        if (default !in rates) throw DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE)
        rates.rateBetween(default, code)
            ?: throw DomainException(DomainError.CURRENCY_HAS_NO_ONLINE_RATE, "The service does not know $code")
    }
}
