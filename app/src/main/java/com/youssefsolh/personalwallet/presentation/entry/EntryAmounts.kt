package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.atRecordedRate
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.fee.readFee
import com.youssefsolh.personalwallet.presentation.rates.RateChoice
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import java.math.BigDecimal

/*
 * The amounts on the form of a transaction. A transfer can have three: what leaves one wallet, what
 * arrives in the other one when that has another currency, and what the transfer costs.
 */

internal val Wallet?.decimals: Int get() = this?.unit?.decimals ?: CurrencyDecimals.DEFAULT

internal fun AddTransactionUiState.readAmount(): MoneyParser.Result =
    readAmount(amount, decimals, stored?.let(::amountHere))

/** Only a transfer costs something. */
internal fun AddTransactionUiState.readFee(): MoneyParser.Result =
    if (type == TransactionType.TRANSFER) {
        readFee(fee, sourceWallet, storedFee?.let(::amountHere))
    } else {
        MoneyParser.Result.Ok(BigDecimal.ZERO)
    }

/**
 * The amount of a [transaction] that is stored, of a shared one what was paid for everybody. Null when the form has another
 * currency: there the same number is another amount.
 */
internal fun AddTransactionUiState.amountHere(transaction: Transaction): BigDecimal? {
    val storedIn = if (transaction.type == TransactionType.INCOME) transaction.toWalletId else transaction.fromWalletId
    val storedCode = if (transaction.isPaidByOthers) transaction.originalCurrency else allWallets.find { it.id == storedIn }?.currency
    return (transaction.sharedTotal ?: transaction.amount).takeIf { storedCode == currencyCode }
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
    val from = currencies.find { it.code == sourceWallet?.currency }
    val to = currencies.find { it.code == destinationWallet?.currency }
    recorded?.let { transfer ->
        return transfer.destinationAmount?.let { transfer.atRecordedRate(amount, it, from, to, destinationWallet.decimals) }
    }
    return if (from == null || to == null) null else from.convert(amount, to)
}

/** What arrives at the first rates and at the second ones, when that differs. */
val AddTransactionUiState.arrivesAtBothRates: Pair<BigDecimal, BigDecimal>?
    get() {
        val amount = (readAmount() as? MoneyParser.Result.Ok)?.value?.takeIf { isBetweenCurrencies } ?: return null
        val to = currencies.find { it.code == destinationWallet?.currency } ?: return null
        return currencies.find { it.code == sourceWallet?.currency }?.convertAtBoth(amount, to)
    }

/** The text in the field for what arrived: what the user has typed, otherwise what is expected. */
val AddTransactionUiState.received: String
    get() = receivedInput
        ?: (arrivesAtBothRates?.let { receivedRate?.of(it) } ?: expectedToArrive)?.let { MoneyFormatter.plain(it, destinationWallet.decimals) }.orEmpty()

/** With what the user has typed as arrived, or has tapped: then it goes on following that rate. */
internal fun AddTransactionUiState.withReceived(text: String): AddTransactionUiState {
    val rate = RateChoice.behind(text, arrivesAtBothRates, destinationWallet.decimals)
    return copy(receivedInput = text.takeIf { rate == null }, receivedRate = rate, receivedError = null)
}

/** What the user says has arrived, when that is something else than the form would say by itself. */
internal val AddTransactionUiState.receivedByHand: String?
    get() = (receivedRate?.name ?: receivedInput)?.takeUnless {
        received.isEmpty() || received == copy(receivedInput = null, receivedRate = null).received
    }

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

/** What a transfer takes out of the wallet, its fee included. Null for anything else, and without a valid amount. */
private val AddTransactionUiState.taken: BigDecimal?
    get() {
        val sent = (readAmount() as? MoneyParser.Result.Ok)?.value?.takeIf { type == TransactionType.TRANSFER } ?: return null
        return sent + ((readFee() as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO)
    }

private val AddTransactionUiState.takesTooMuch: Boolean
    get() = taken?.let { taken -> available?.let { taken > it } } == true

/** The balance of the wallet will go below zero. Allowed, but worth pointing out, unless it is a credit card, which is meant for that. */
val AddTransactionUiState.overdraws: Boolean get() = takesTooMuch && sourceWallet?.isGoal == false && sourceWallet?.isCard == false

/** Unlike a wallet, a savings goal can't be overdrawn. A transfer that is stored like that can still be edited otherwise. */
val AddTransactionUiState.takesMoreThanSaved: Boolean
    get() = takesTooMuch && sourceWallet?.isGoal == true &&
        !(stored != null && stored.fromWalletId == sourceWalletId && taken?.compareTo(stored.amount) == 0)

/** Whether no savings goal has a part in it. */
val AddTransactionUiState.isBetweenEverydayWallets: Boolean
    get() = sourceWallet?.isGoal != true && destinationWallet?.isGoal != true

/**
 * Whether the user can say if this is a debt: not once it has been settled, and not of what has settled
 * one. Money that is put aside for a goal is nobody's debt: when the goal is reached and closed, there
 * would be nothing left to pay it back with. Nor is paying a credit card, or cash from one: the card knows what is owed.
 */
val AddTransactionUiState.canBeDebt: Boolean
    get() = type == TransactionType.TRANSFER && otherWallets.isNotEmpty() &&
        isBetweenEverydayWallets &&
        (isDebt || sourceWallet?.isCard != true && destinationWallet?.isCard != true) &&
        stored?.debtSettled != true && stored?.categoryId != SystemCategories.SETTLEMENT
