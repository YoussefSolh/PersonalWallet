package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.withShownSymbols
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import java.math.BigDecimal

/** The exchange rate of a currency in a form: typed, fetched from the internet, or left empty. */
data class RateInput(
    /** What one unit of the default currency is in this one, as plain text, see [MoneyParser.parseRate]. */
    val text: String = "",
    /** When the rate in [text] was fetched. Null for one the user has typed. */
    val fetchedAt: Long? = null,
    val isFetching: Boolean = false,
    val error: UiText? = null
) {
    /** Null until there is a valid one. */
    val value: BigDecimal? get() = (MoneyParser.parseRate(text) as? MoneyParser.Result.Ok)?.value

    /** What is typed is the user's own rate, also while one is being fetched. */
    fun typed(text: String) = RateInput(text = MoneyParser.shorten(text))

    /** With a message when the field holds something that is not a rate. Nothing at all is fine. */
    fun checked(): RateInput {
        val problem = if (text.isBlank()) null else MoneyParser.parseRate(text) as? MoneyParser.Result.Error
        return copy(error = problem?.toRateMessage())
    }
}

fun MoneyParser.Result.Error.toRateMessage(): UiText = when (reason) {
    MoneyParser.Reason.REQUIRED -> uiText(R.string.error_rate_required)
    MoneyParser.Reason.NOT_POSITIVE -> uiText(R.string.error_rate_not_positive)
    MoneyParser.Reason.TOO_MANY_DECIMALS -> uiText(R.string.error_amount_decimals, Limits.STORED_DECIMALS)
    else -> toUiText()
}

/** Fetches the rate of the currency [code] into a form, whose rate [update] changes. */
suspend fun GetOnlineRateUseCase.fetchInto(code: String, update: ((RateInput) -> RateInput) -> Unit) {
    update { it.copy(isFetching = true, error = null) }
    val startedAt = System.currentTimeMillis()
    val result = this(code)
    update { rate ->
        when {
            // The user has typed one meanwhile
            !rate.isFetching -> rate
            else -> result.fold(
                onSuccess = { RateInput(text = it.toPlainString(), fetchedAt = startedAt) },
                onFailure = { e -> rate.copy(isFetching = false, error = e.toUiText(R.string.currency_rate_fetch_failed)) }
            )
        }
    }
}

/** A currency chosen in a form that the app does not have yet. It is added together with what the form is for. */
data class NewCurrency(val currency: CatalogCurrency, val rate: RateInput = RateInput()) {

    fun checked() = copy(rate = rate.checked())

    /** As it would be in the app, next to the ones that are there: another may have the same symbol. */
    fun preview(others: List<Currency>): Currency = (others + toCurrency(now = 0L)).withShownSymbols().last()

    fun toCurrency(now: Long) = Currency(
        code = currency.code,
        name = currency.name,
        symbol = currency.symbol,
        // Zero stands for none, see Currency.hasRate
        exchangeRateToDefault = rate.value ?: BigDecimal.ZERO,
        isManualRate = rate.value != null && rate.fetchedAt == null,
        createdAt = now,
        updatedAt = now,
        lastRateUpdate = rate.fetchedAt,
        decimals = currency.decimals
    )

    companion object {
        /** Brings back what a form kept while Android had closed the app. */
        fun restored(code: String?, rate: String?, fetchedAt: String?): NewCurrency? {
            val currency = code?.takeIf { rate != null }?.let { CurrencyCatalog.find(it) } ?: return null
            return NewCurrency(currency, RateInput(rate.orEmpty(), fetchedAt?.toLongOrNull()))
        }
    }
}
