package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.inProportion
import com.youssefsolh.personalwallet.presentation.fee.readFee
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import java.math.BigDecimal

/*
 * The amounts on the form of a transaction. A transfer can have three: what leaves one wallet, what
 * arrives in the other one when that has another currency, and what the transfer costs.
 */

internal val Wallet?.decimals: Int get() = this?.unit?.decimals ?: CurrencyDecimals.DEFAULT

internal fun AddTransactionUiState.readAmount(): MoneyParser.Result =
    readAmount(amount, sourceWallet.decimals, stored?.let(::amountHere))

/** Only a transfer costs something. */
internal fun AddTransactionUiState.readFee(): MoneyParser.Result =
    if (type == TransactionType.TRANSFER) {
        readFee(fee, sourceWallet, storedFee?.let(::amountHere))
    } else {
        MoneyParser.Result.Ok(BigDecimal.ZERO)
    }

/** The amount of a [transaction] that is stored. Null when the wallet on the form has another currency: there the same number is another amount. */
private fun AddTransactionUiState.amountHere(transaction: Transaction): BigDecimal? {
    val storedIn = if (transaction.type == TransactionType.INCOME) transaction.toWalletId else transaction.fromWalletId
    return transaction.amount.takeIf { allWallets.find { it.id == storedIn }?.currency == sourceWallet?.currency }
}

// What arrives

/** Whether the money goes to a wallet with another currency, so that the transfer has two amounts. */
val AddTransactionUiState.isBetweenCurrencies: Boolean
    get() {
        val from = sourceWallet ?: return false
        val to = destinationWallet ?: return false
        return type == TransactionType.TRANSFER && from.currency != to.currency
    }

/** The edited transfer, as long as it is still between its two wallets. Then it keeps the rate it was recorded at. */
private val AddTransactionUiState.recorded: Transaction?
    get() = stored?.takeIf {
        it.type == TransactionType.TRANSFER && it.destinationAmount != null && it.amount.signum() > 0 &&
            it.fromWalletId == sourceWalletId && it.toWalletId == destinationWallet?.id
    }

val AddTransactionUiState.keepsRecordedRate: Boolean get() = recorded != null

/** Whether the app knows a rate between the two currencies. */
val AddTransactionUiState.hasRate: Boolean get() = convert(BigDecimal.ONE) != null

/** What arrives when nobody says otherwise. Null without a rate, and as long as there is no valid amount. */
val AddTransactionUiState.expectedToArrive: BigDecimal?
    get() = (readAmount() as? MoneyParser.Result.Ok)?.value?.takeIf { isBetweenCurrencies }?.let(::convert)

private fun AddTransactionUiState.convert(amount: BigDecimal): BigDecimal? {
    recorded?.let { transfer ->
        return transfer.destinationAmount?.let { transfer.inProportion(it, amount, destinationWallet.decimals) }
    }
    val from = currencies.find { it.code == sourceWallet?.currency } ?: return null
    val to = currencies.find { it.code == destinationWallet?.currency } ?: return null
    return from.convert(amount, to)
}

/** The text in the field for what arrived: what the user has typed, otherwise what is expected. */
val AddTransactionUiState.received: String
    get() = receivedInput ?: expectedToArrive?.let { MoneyFormatter.plain(it, destinationWallet.decimals) }.orEmpty()

/** What the user says has arrived, when that is something else than the form would say by itself. */
internal val AddTransactionUiState.receivedByHand: String?
    get() = receivedInput?.takeUnless { it.isEmpty() || it == copy(receivedInput = null).received }

/** Null within one currency: there just the amount arrives. */
internal fun AddTransactionUiState.readReceived(): MoneyParser.Result? {
    if (!isBetweenCurrencies) return null
    // What is stored stays what it is, also with more decimals than can be typed. Anything else is checked as if typed
    val unchanged = expectedToArrive?.takeIf { it == recorded?.destinationAmount }
    return readAmount(received, destinationWallet.decimals, unchanged)
}

// What the wallet has

/** What the wallet holds without the edited transaction, which its balance has in it already. */
val AddTransactionUiState.available: BigDecimal?
    get() = sourceWallet?.let { it.balance - (listOfNotNull(stored, storedFee).changesByWallet()[it.id] ?: BigDecimal.ZERO) }

/** The transfer takes more than the wallet holds, its fee included. Allowed, but worth pointing out. */
val AddTransactionUiState.overdraws: Boolean
    get() {
        if (type != TransactionType.TRANSFER) return false
        val sent = (readAmount() as? MoneyParser.Result.Ok)?.value ?: return false
        val fee = (readFee() as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO
        return available?.let { sent + fee > it } == true
    }

/** Whether the user can say if this is a debt: not once it has been settled, and not of what has settled one. */
val AddTransactionUiState.canBeDebt: Boolean
    get() = type == TransactionType.TRANSFER && otherWallets.isNotEmpty() &&
        stored?.debtSettled != true && stored?.categoryId != SystemCategories.SETTLEMENT
