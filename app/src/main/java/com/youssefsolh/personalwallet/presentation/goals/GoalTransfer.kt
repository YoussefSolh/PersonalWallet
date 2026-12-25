package com.youssefsolh.personalwallet.presentation.goals

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.presentation.rates.RateChoice
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import java.math.BigDecimal

/** A transfer between a savings goal and a wallet, as far as it is filled in. */
data class GoalTransfer(
    /** Everyday wallets and savings goals. */
    val wallets: List<Wallet> = emptyList(),
    val currencies: List<Currency> = emptyList(),
    val fromWalletId: String? = null,
    val toWalletId: String? = null,
    /** The amount in the source wallet's currency, as plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    /** What the user typed as the amount received; null while it follows the saved rate. */
    val receivedInput: String? = null,
    /** The one of two exchange rates that the user has tapped for it, instead of typing. */
    val receivedRate: RateChoice? = null,
    val toError: UiText? = null,
    val amountError: UiText? = null,
    val receivedError: UiText? = null,
    /** The wallets have not arrived yet. */
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** The wallets could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused transfer. */
    val message: UiText? = null
) {
    val fromWallet: Wallet? get() = wallets.find { it.id == fromWalletId }
    val toWallet: Wallet? get() = wallets.find { it.id == toWalletId && it.id != fromWalletId }

    /** Every wallet except the source. */
    val destinationChoices: List<Wallet> get() = wallets.filter { it.id != fromWalletId }

    val isCrossCurrency: Boolean
        get() {
            val from = fromWallet ?: return false
            val to = toWallet ?: return false
            return from.currency != to.currency
        }

    val sentDecimals: Int get() = fromWallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT
    val receivedDecimals: Int get() = toWallet?.unit?.decimals ?: CurrencyDecimals.DEFAULT

    /** The amount typed, when it is a valid one. */
    private val parsedAmount: BigDecimal? get() = MoneyParser.parsePlainOrNull(amount, sentDecimals)

    /** Whether the app knows a rate between the two currencies. */
    val hasRate: Boolean get() = convert(BigDecimal.ONE) != null

    /**
     * What the destination receives at the saved rates. Null within one currency, while
     * there is no valid amount, or when a rate is missing.
     */
    val convertedAmount: BigDecimal? get() = if (isCrossCurrency) parsedAmount?.let(::convert) else null

    /** The same at the first rates and at the second ones, when that differs. */
    val convertedAtBoth: Pair<BigDecimal, BigDecimal>?
        get() {
            val amount = parsedAmount?.takeIf { isCrossCurrency } ?: return null
            val to = currencies.find { it.code == toWallet?.currency } ?: return null
            return currencies.find { it.code == fromWallet?.currency }?.convertAtBoth(amount, to)
        }

    private fun convert(amount: BigDecimal): BigDecimal? {
        val fromCurrency = currencies.find { it.code == fromWallet?.currency } ?: return null
        val toCurrency = currencies.find { it.code == toWallet?.currency } ?: return null
        return fromCurrency.convert(amount, toCurrency)
    }

    /** The text of the "amount received" field. */
    val received: String
        get() = receivedInput
            ?: (convertedAtBoth?.let { receivedRate?.of(it) } ?: convertedAmount)?.let { MoneyFormatter.plain(it, receivedDecimals) }.orEmpty()

    /** Whether the user has said what arrives. */
    val isReceivedByHand: Boolean get() = receivedInput != null || receivedRate != null

    /** What the user has said about it, for keeping the form: an amount or the name of a rate. */
    val receivedByHand: String? get() = receivedRate?.name ?: receivedInput

    fun withReceivedByHand(kept: String?): GoalTransfer =
        copy(receivedInput = kept.takeIf { RateChoice.named(kept) == null }, receivedRate = RateChoice.named(kept))

    /** With what the user has typed, or has tapped: then it goes on following that rate. */
    fun withReceived(text: String): GoalTransfer {
        val rate = RateChoice.behind(text, convertedAtBoth, receivedDecimals)
        return copy(receivedInput = text.takeIf { rate == null }, receivedRate = rate, receivedError = null)
    }

    /** It follows the saved rate again. */
    fun withoutReceived(): GoalTransfer = copy(receivedInput = null, receivedRate = null, receivedError = null)

    /** The transfer takes more than the source wallet holds. Allowed, but worth pointing out. */
    val overdraws: Boolean
        get() {
            val sent = parsedAmount ?: return false
            return fromWallet?.let { sent > it.balance } == true
        }
}
