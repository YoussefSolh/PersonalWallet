package com.youssefsolh.personalwallet.presentation.worth

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetOnlineRateUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.NewCurrency
import com.youssefsolh.personalwallet.presentation.viewmodel.fetchInto
import javax.inject.Inject

/** The currency on the form of a loan or a thing: one of the app, or any other from the list of all. */
data class CurrencyChoice(
    val currencies: List<Currency> = emptyList(),
    val code: String? = null,
    /** Set when the chosen one is not in the app yet. It is added together with what the form is about. */
    val new: NewCurrency? = null,
    val error: UiText? = null
) {
    val currency: Currency? get() = currencies.firstOrNull { it.code == code } ?: new?.preview(others = currencies)
    val decimals: Int get() = currency?.decimals ?: CurrencyDecimals.DEFAULT
    val defaultCode: String? get() = currencies.firstOrNull { it.isDefault }?.code
    val hasErrors: Boolean get() = error != null || new?.rate?.error != null

    fun with(currencies: List<Currency>) = copy(currencies = currencies, code = code ?: currencies.firstOrNull { it.isDefault }?.code)

    fun chosen(currency: CatalogCurrency) =
        copy(code = currency.code, error = null, new = NewCurrency(currency).takeIf { currencies.none { it.code == currency.code } })

    /** The user has added one of their own on a screen of its own. */
    fun added(code: String) = copy(code = code, error = null, new = null)

    fun rateTyped(text: String) = copy(new = new?.let { it.copy(rate = it.rate.typed(text)) })

    fun checked() = copy(error = if (code == null) uiText(R.string.error_currency_required) else null, new = new?.checked())

    fun kept(): Map<String, String?> = mapOf("currency" to code, "rate" to new?.rate?.text, "fetched" to new?.rate?.fetchedAt?.toString())

    fun restored(kept: Map<String, String?>) =
        copy(code = kept["currency"] ?: code, new = NewCurrency.restored(kept["currency"], kept["rate"], kept["fetched"]))
}

/** What a [CurrencyChoice] needs from outside. */
class CurrencyChooser @Inject constructor(private val addCurrency: AddCurrencyUseCase, private val getOnlineRate: GetOnlineRateUseCase) {

    suspend fun fetchRate(choice: CurrencyChoice, change: ((CurrencyChoice) -> CurrencyChoice) -> Unit) {
        val new = choice.new?.takeIf { !it.rate.isFetching } ?: return
        getOnlineRate.fetchInto(new.currency.code) { changeRate ->
            // Unless another currency was chosen while the answer was on its way
            change { now -> now.copy(new = now.new?.let { if (it.currency.code == new.currency.code) it.copy(rate = changeRate(it.rate)) else it }) }
        }
    }

    /** It stays in the app even when the rest can't be saved: then it can be chosen again. */
    suspend fun addNew(choice: CurrencyChoice, now: Long): CurrencyChoice {
        val currency = choice.new?.toCurrency(now) ?: return choice
        addCurrency(currency).getOrThrow()
        return choice.copy(currencies = choice.currencies.filterNot { it.code == currency.code } + currency, new = null)
    }
}
