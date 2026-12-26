package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.hasSoundParts
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import java.math.BigDecimal
import java.util.UUID

/**
 * Fills in which currency each transaction is in, for backups of the first format: it has the US
 * dollar for all of them. That was the default currency then, and what other currencies were worth
 * in it, nobody knows.
 */
fun BackupData.withTransactionCurrencies(): BackupData {
    if (BackupData.majorVersion(version) >= BackupData.VERSION_WITH_CURRENCIES) return this
    val currencyOf = wallets.associate { it.id to it.currency }
    return copy(
        transactions = transactions.map { transaction ->
            val walletId = if (transaction.type == TransactionType.INCOME) transaction.toWalletId else transaction.fromWalletId
            val code = currencyOf[walletId] ?: return@map transaction
            val isInDefault = code == transaction.defaultCurrency
            transaction.copy(
                originalCurrency = code,
                exchangeRate = if (isInDefault) BigDecimal.ONE else BigDecimal.ZERO,
                amountInDefaultCurrency = if (isInDefault) transaction.amount else BigDecimal.ZERO
            )
        }
    )
}

/**
 * Fills in what a transfer credited, for backups made before that was stored. Without it
 * a transfer between currencies would later be reversed by the wrong amount.
 *
 * The rates are the backup's own. The oldest backups have none and use [deviceCurrencies]. Where
 * those don't help either it is zero, which nobody takes for the amount that arrived. The balance
 * was right without it.
 */
fun BackupData.withDestinationAmounts(deviceCurrencies: List<Currency>): BackupData {
    val walletsById = wallets.associateBy { it.id }
    val currenciesByCode = currencies.ifEmpty { deviceCurrencies }.associateBy { it.code }
    return copy(
        transactions = transactions.map { transaction ->
            if (transaction.type != TransactionType.TRANSFER || transaction.destinationAmount != null) {
                return@map transaction
            }
            val from = walletsById[transaction.fromWalletId]?.currency
            val to = walletsById[transaction.toWalletId]?.currency
            val credited = if (from == to || from == null || to == null) {
                transaction.amount
            } else {
                currenciesByCode[to]?.let { currenciesByCode[from]?.convert(transaction.amount, it) } ?: BigDecimal.ZERO
            }
            transaction.copy(destinationAmount = credited.requireStorable())
        }
    )
}

/** Fills in how many decimals each currency has, for backups made before that was stored. */
fun BackupData.withCurrencyDecimals(): BackupData {
    if (BackupData.majorVersion(version) >= BackupData.VERSION_WITH_CURRENCY_DECIMALS) return this
    return copy(currencies = currencies.map { it.copy(decimals = CurrencyDecimals.of(it.code)) })
}

/**
 * Fills in the starting balances for backups made before they were stored: whatever the
 * transactions leave unexplained was there at the start.
 */
fun BackupData.withOpeningBalances(): BackupData {
    if (BackupData.majorVersion(version) >= BackupData.VERSION_WITH_OPENING_BALANCES) return this
    val changes = transactions.filterNot { it.isDeleted }.changesByWallet()
    return copy(
        wallets = wallets.map {
            it.copy(openingBalance = (it.balance - (changes[it.id] ?: BigDecimal.ZERO)).requireStorable())
        }
    )
}

/** More than anybody splits a receipt into. */
private const val MOST_PARTS = 100

/**
 * Where the parts of a transaction do not make it up, it counts with its whole amount for its own category, as one
 * that was never split. The money moved, so the transaction itself is never left out.
 */
fun BackupData.withSoundParts(): BackupData = copy(
    transactions = transactions.map { if (it.parts.isEmpty() || it.hasUsableParts) it else it.copy(parts = emptyList()) }
)

private val Transaction.hasUsableParts: Boolean
    get() = hasSoundParts && parts.size <= MOST_PARTS && !isTransferFee &&
        parts.none { it.categoryId.length !in 1..MAX_ID_LENGTH || it.categoryId in SystemCategories.ids }

/**
 * The same data under new ids, for when that of another owner on the device already holds rows
 * with the old ones. Built-in categories belong to nobody and keep theirs.
 */
fun BackupData.withFreshIds(newId: () -> String = { UUID.randomUUID().toString() }): BackupData {
    val walletIds = wallets.associate { it.id to newId() }
    val transactionIds = transactions.associate { it.id to newId() }
    val categoryIds = categories.filterNot { it.isDefault }.associate { it.id to newId() }
    val debitCardIds = debitCards.associate { it.id to newId() }
    val debtIds = personDebts.associate { it.id to newId() }
    val setOffIds = debtPayments.mapNotNull { it.setOffId }.distinct().associateWith { newId() }
    val ruleIds = recurring.associate { it.id to newId() }
    val circleIds = circles.associate { it.id to newId() }
    val memberIds = circleMembers.associate { it.id to newId() }
    val loanIds = loans.associate { it.id to newId() }
    val belongingIds = belongings.associate { it.id to newId() }
    return copy(
        wallets = wallets.map { it.copy(id = walletIds.getValue(it.id)) },
        categories = categories.map { category ->
            category.copy(
                id = categoryIds[category.id] ?: category.id,
                parentId = category.parentId?.let { categoryIds[it] ?: it }
            )
        },
        transactions = transactions.map { transaction ->
            transaction.copy(
                id = transactionIds.getValue(transaction.id),
                categoryId = categoryIds[transaction.categoryId] ?: transaction.categoryId,
                parts = transaction.parts.map { it.copy(categoryId = categoryIds[it.categoryId] ?: it.categoryId) },
                fromWalletId = transaction.fromWalletId?.let { walletIds[it] ?: it },
                toWalletId = transaction.toWalletId?.let { walletIds[it] ?: it },
                relatedTransactionId = transaction.relatedTransactionId?.let { transactionIds[it] ?: it },
                debitCardId = transaction.debitCardId?.let { debitCardIds[it] ?: it }
            )
        },
        debitCards = debitCards.map { it.copy(id = debitCardIds.getValue(it.id), walletId = walletIds[it.walletId] ?: it.walletId) },
        personDebts = personDebts.map { debt ->
            debt.copy(
                id = debtIds.getValue(debt.id),
                transactionId = debt.transactionId?.let { transactionIds[it] ?: it },
                expenseId = debt.expenseId?.let { transactionIds[it] }
            )
        },
        debtPayments = debtPayments.map { payment ->
            payment.copy(
                id = newId(),
                debtId = debtIds[payment.debtId] ?: payment.debtId,
                transactionId = payment.transactionId?.let { transactionIds[it] ?: it },
                setOffId = payment.setOffId?.let(setOffIds::getValue)
            )
        },
        attachments = attachments.map { photo ->
            // The file keeps its name: the replaced data may still refer to the same one
            photo.copy(
                id = newId(),
                recordId = transactionIds[photo.recordId] ?: debtIds[photo.recordId] ?: photo.recordId
            )
        },
        budgets = budgets.map { it.copy(id = newId(), categoryId = categoryIds[it.categoryId] ?: it.categoryId) },
        recurring = recurring.map { rule ->
            rule.copy(
                id = ruleIds.getValue(rule.id),
                categoryId = categoryIds[rule.categoryId] ?: rule.categoryId,
                fromWalletId = rule.fromWalletId?.let { walletIds[it] ?: it },
                toWalletId = rule.toWalletId?.let { walletIds[it] ?: it },
                debitCardId = rule.debitCardId?.let { debitCardIds[it] ?: it }
            )
        },
        // Here a link without an aim would only be in the way, see [withSoundRecords]
        circles = circles.map { circle -> circle.copy(id = circleIds.getValue(circle.id), walletId = circle.walletId?.let { walletIds[it] }) },
        circleMembers = circleMembers.map { it.copy(id = memberIds.getValue(it.id), circleId = circleIds[it.circleId] ?: it.circleId) },
        circlePayments = circlePayments.map { payment ->
            payment.copy(
                id = newId(),
                circleId = circleIds[payment.circleId] ?: payment.circleId,
                memberId = memberIds[payment.memberId] ?: payment.memberId,
                transactionId = payment.transactionId?.let { transactionIds[it] }
            )
        },
        loans = loans.map { loan ->
            loan.copy(
                id = loanIds.getValue(loan.id),
                walletId = loan.walletId?.let { walletIds[it] },
                recurringId = loan.recurringId?.let { ruleIds[it] },
                receivedTransactionId = loan.receivedTransactionId?.let { transactionIds[it] }
            )
        },
        loanPayments = loanPayments.map { payment ->
            payment.copy(
                id = newId(),
                loanId = loanIds[payment.loanId] ?: payment.loanId,
                transactionId = payment.transactionId?.let { transactionIds[it] },
                interestTransactionId = payment.interestTransactionId?.let { transactionIds[it] }
            )
        },
        belongings = belongings.map { it.copy(id = belongingIds.getValue(it.id)) },
        belongingValues = belongingValues.map { it.copy(id = newId(), belongingId = belongingIds[it.belongingId] ?: it.belongingId) }
    )
}
