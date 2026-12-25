package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * A currency a wallet can be denominated in.
 *
 * [exchangeRateToDefault] is how many units of this currency equal one unit of the
 * default currency (e.g. EUR = 0.92 when USD is the default). It is zero as long as nobody has
 * entered or fetched one, see [hasRate].
 */
@Serializable
data class Currency(
    val code: String,
    val name: String,
    /** As the user has set it. Amounts are written with [shownSymbol]. */
    val symbol: String,
    val exchangeRateToDefault: @Serializable(with = BigDecimalSerializer::class) BigDecimal = BigDecimal.ONE,
    val isDefault: Boolean = false,
    /** Without a meaning today. It was set for a currency that came with the app and could not be deleted. */
    val isSystemCurrency: Boolean = false,
    val isManualRate: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastRateUpdate: Long? = null,
    /** How many decimals amounts are written with: 2 for most, 0 for the yen, 3 for the Kuwaiti dinar. */
    val decimals: Int = 2,
    /**
     * Another rate for the same currency, counted like [exchangeRateToDefault]: some countries have an official rate and
     * one that people really get. Null when the user has none.
     */
    val secondRate: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null,
    /** Whether amounts are converted with [secondRate]. */
    val usesSecondRate: Boolean = false,
    /** Set while another currency in the app has the same [symbol]. */
    @Transient
    val clearSymbol: String? = null
) {
    val shownSymbol: String get() = clearSymbol ?: symbol

    /** How amounts in this currency are written. */
    val unit: MoneyUnit get() = MoneyUnit(shownSymbol, decimals)

    /** [exchangeRateToDefault], except that the default currency is what the others are counted from. */
    val firstRate: BigDecimal get() = if (isDefault) BigDecimal.ONE else exchangeRateToDefault

    /** The one of the two rates that amounts are converted with. */
    val rateInUse: BigDecimal
        get() = if (!isDefault && usesSecondRate && secondRate != null && secondRate.signum() > 0) secondRate else firstRate

    /**
     * When the rate was fetched from the internet. Null for one that the user has typed, and for
     * one that came with the app: those of earlier versions have the time the row was made.
     */
    val onlineSince: Long? get() = lastRateUpdate?.takeIf { !isManualRate && it != createdAt }

    /** Whether the user has given it a second rate, whichever of the two is in use. */
    val hasSecondRate: Boolean get() = !isDefault && secondRate != null && secondRate.signum() > 0

    /** Whether amounts can be converted from and to this currency. */
    val hasRate: Boolean get() = rateInUse.signum() > 0

    /**
     * What [amount] of this currency is in [target], rounded to the decimals of [target]. Null
     * when one of the two has no rate: then nobody knows.
     */
    fun convert(amount: BigDecimal, target: Currency): BigDecimal? = when {
        code == target.code -> amount
        !hasRate || !target.hasRate -> null
        // Rounded once, at the end
        else -> (amount * target.rateInUse).divide(rateInUse, target.decimals, RoundingMode.HALF_UP)
    }

    /**
     * What [amount] of this currency is in [target] at the first rates and at the second ones, for the user to choose from.
     * Null when it is the same, or when there is only one.
     */
    fun convertAtBoth(amount: BigDecimal, target: Currency): Pair<BigDecimal, BigDecimal>? {
        if (!hasSecondRate && !target.hasSecondRate) return null
        val first = copy(usesSecondRate = false).convert(amount, target.copy(usesSecondRate = false)) ?: return null
        val second = copy(usesSecondRate = true).convert(amount, target.copy(usesSecondRate = true)) ?: return null
        return (first to second).takeIf { first.compareTo(second) != 0 }
    }

    companion object {
        /**
         * For calculating rates. Counts significant digits, not decimals, so a small rate
         * (one LBP in USD is 0.0000111...) keeps as much precision as a large one.
         */
        val RATE_PRECISION: MathContext = MathContext(20, RoundingMode.HALF_UP)
    }
}
