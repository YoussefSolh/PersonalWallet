package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.isStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import javax.inject.Inject

/**
 * Brings exchange rates up to date from the internet. A rate the user set is never touched,
 * and a currency the service does not know keeps the rate it has. So does one whose new rate
 * looks wrong (see [RateJumpRule]), until the user has looked at it.
 */
class UpdateExchangeRatesUseCase @Inject constructor(
    private val source: ExchangeRateSource,
    private val currencyRepository: CurrencyRepository,
    private val transactionRunner: TransactionRunner
) {
    /**
     * [updated] rates are current now; the service has none for the codes in [unknown], and
     * those in [skipped] are for the user to decide on.
     */
    data class Outcome(val updated: Int, val unknown: List<String>, val skipped: List<SkippedRate> = emptyList())

    suspend operator fun invoke(now: Long): Result<Outcome> = resultOf {
        val rates = source.latestRates().getOrThrow()
        transactionRunner.runInTransaction {
            // Read here, not before the download: the default may have changed meanwhile
            val currencies = currencyRepository.getAllCurrencies().first()
            val default = currencies.firstOrNull { it.isDefault }
            val defaultRate = default?.let { rates[it.code] }
                ?: throw DomainException(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE)

            var updated = 0
            val unknown = mutableListOf<String>()
            val skipped = mutableListOf<SkippedRate>()
            currencies.filter { !it.isDefault && !it.isManualRate }.forEach { currency ->
                val rate = rates[currency.code]
                    ?.divide(defaultRate, Currency.RATE_PRECISION)?.round(DIGITS)?.stripTrailingZeros()
                    ?.takeIf { it.isStorable() }
                when {
                    rate == null -> unknown += currency.code
                    RateJumpRule.isJump(saved = currency.exchangeRateToDefault, online = rate) ->
                        skipped += SkippedRate(currency.code, default.code, rate)
                    else -> {
                        save(currency, rate, now)
                        updated++
                    }
                }
            }
            Outcome(updated, unknown, skipped)
        }
    }

    /** Saves a rate that was skipped, after the user has looked at it and wants it. */
    suspend fun useSkipped(skipped: SkippedRate, now: Long): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val currency = currencyRepository.getCurrencyByCode(skipped.code)
                ?: throw DomainException(DomainError.CURRENCY_NOT_FOUND, "This currency no longer exists")
            check(currencyRepository.getDefaultCurrencySync()?.code == skipped.baseCode) { "The default has changed since" }
            save(currency, skipped.rate, now)
        }
    }

    private suspend fun save(currency: Currency, rate: BigDecimal, now: Long) = currencyRepository.updateCurrency(
        currency.copy(exchangeRateToDefault = rate, updatedAt = now, lastRateUpdate = now)
    )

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

/**
 * Whether an online rate is so far from the saved one that a mistake is likelier than a day's
 * change: more than three times as high, or less than a third. The total and the amounts of
 * recurring transfers follow the rates, so a wrong one would do harm before anyone notices.
 */
object RateJumpRule {
    private val FACTOR = BigDecimal(3)

    fun isJump(saved: BigDecimal, online: BigDecimal): Boolean =
        // With no usable rate so far there is nothing to compare with
        saved.signum() > 0 && (online > saved * FACTOR || online * FACTOR < saved)

    /**
     * The skipped rates the user should still look at, each with its currency. Those are gone
     * whose currency has been deleted or given another rate since, and all of them when there
     * is another default currency, because the rates were counted from the old one.
     */
    fun stillToCheck(skipped: List<SkippedRate>, currencies: List<Currency>): List<Pair<Currency, SkippedRate>> {
        val default = currencies.firstOrNull { it.isDefault } ?: return emptyList()
        return skipped.filter { it.baseCode == default.code }.mapNotNull { rate ->
            currencies.find { it.code == rate.code && !it.isManualRate && isJump(it.exchangeRateToDefault, rate.rate) }
                ?.let { it to rate }
        }
    }
}
