package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.MathContext
import java.math.RoundingMode
import javax.inject.Inject

/**
 * Brings exchange rates up to date from the internet. A rate the user set is never touched,
 * and a currency the service does not know keeps the rate it has.
 */
class UpdateExchangeRatesUseCase @Inject constructor(
    private val source: ExchangeRateSource,
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    /** [updated] rates are current now; the service has none for the codes in [unknown]. */
    data class Outcome(val updated: Int, val unknown: List<String>)

    suspend operator fun invoke(now: Long): Result<Outcome> = resultOf {
        val rates = source.latestRates().getOrThrow()
        transactionRunner.runInTransaction {
            // Read here, not before the download: the default may have changed meanwhile
            val currencies = currencyRepository.getAllCurrencies().first()
            val default = currencies.firstOrNull { it.isDefault }
            val defaultRate = default?.let { rates[it.code] }
                ?: throw DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE)

            val (known, unknown) = currencies.filter { !it.isDefault && !it.isManualRate }.partition { it.code in rates }
            known.forEach { currency ->
                currencyRepository.updateCurrency(
                    currency.copy(
                        exchangeRateToDefault = rates.getValue(currency.code)
                            .divide(defaultRate, Currency.RATE_PRECISION).round(DIGITS).stripTrailingZeros(),
                        updatedAt = now,
                        lastRateUpdate = now
                    )
                )
            }
            Outcome(updated = known.size, unknown = unknown.map { it.code })
        }
    }

    private companion object {
        /** More than the service gives; the rest would only be noise from the division. */
        val DIGITS = MathContext(10, RoundingMode.HALF_UP)
    }
}

/** Whether the daily update should run now. */
object RateUpdateRule {
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    fun isDue(enabled: Boolean, lastUpdate: Long?, now: Long): Boolean =
        enabled && (lastUpdate == null || now - lastUpdate >= DAY_MILLIS || lastUpdate > now)
}
