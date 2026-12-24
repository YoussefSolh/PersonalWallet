package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * Fills in what a transfer credited, for backups made before that was stored. Without it
 * a transfer between currencies would later be reversed by the wrong amount.
 *
 * The rates are the backup's own. The oldest backups have none and use [deviceCurrencies].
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
            val fromCurrency = currenciesByCode[from]
            val toCurrency = currenciesByCode[to]
            val credited = if (from == to || toCurrency == null ||
                fromCurrency == null || fromCurrency.exchangeRateToDefault.signum() <= 0 ||
                toCurrency.exchangeRateToDefault.signum() <= 0
            ) {
                transaction.amount
            } else {
                toCurrency.fromDefault(fromCurrency.toDefault(transaction.amount)).setScale(2, RoundingMode.HALF_UP)
            }
            transaction.copy(destinationAmount = credited)
        }
    )
}

/**
 * Fills in the starting balances for backups made before they were stored: whatever the
 * transactions leave unexplained was there at the start.
 */
fun BackupData.withOpeningBalances(): BackupData {
    if (BackupData.majorVersion(version) >= BackupData.VERSION_WITH_OPENING_BALANCES) return this
    val changes = transactions.filterNot { it.isDeleted }.changesByWallet()
    return copy(wallets = wallets.map { it.copy(openingBalance = it.balance - (changes[it.id] ?: BigDecimal.ZERO)) })
}

/** Fills in how many decimals each currency is written with, for backups made before that was stored. */
fun BackupData.withCurrencyDecimals(): BackupData {
    if (BackupData.majorVersion(version) >= BackupData.VERSION_WITH_DECIMALS) return this
    return copy(currencies = currencies.map { it.copy(decimals = CurrencyDecimals.of(it.code)) })
}

/**
 * The same data under new ids, for when that of another owner on the device already holds rows
 * with the old ones. Built-in categories belong to nobody and keep theirs.
 */
fun BackupData.withFreshIds(newId: () -> String = { UUID.randomUUID().toString() }): BackupData {
    val walletIds = wallets.associate { it.id to newId() }
    val transactionIds = transactions.associate { it.id to newId() }
    val categoryIds = categories.filterNot { it.isDefault }.associate { it.id to newId() }
    val debtIds = personDebts.associate { it.id to newId() }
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
                fromWalletId = transaction.fromWalletId?.let { walletIds[it] ?: it },
                toWalletId = transaction.toWalletId?.let { walletIds[it] ?: it },
                relatedTransactionId = transaction.relatedTransactionId?.let { transactionIds[it] ?: it }
            )
        },
        personDebts = personDebts.map { debt ->
            debt.copy(
                id = debtIds.getValue(debt.id),
                transactionId = debt.transactionId?.let { transactionIds[it] ?: it }
            )
        },
        debtPayments = debtPayments.map { payment ->
            payment.copy(
                id = newId(),
                debtId = debtIds[payment.debtId] ?: payment.debtId,
                transactionId = payment.transactionId?.let { transactionIds[it] ?: it }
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
                id = newId(),
                categoryId = categoryIds[rule.categoryId] ?: rule.categoryId,
                fromWalletId = rule.fromWalletId?.let { walletIds[it] ?: it },
                toWalletId = rule.toWalletId?.let { walletIds[it] ?: it }
            )
        }
    )
}
