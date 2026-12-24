package com.youssefsolh.personalwallet.testdata

import androidx.room.withTransaction
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType

/** Writes the data into an empty database, as it is and under the ids it has. */
suspend fun TenYears.insertInto(database: WalletDatabase, owner: String) = database.withTransaction {
    currencies.forEach { database.currencyDao().insertCurrency(it.toEntity()) }
    wallets.forEach { database.walletDao().insertWallet(it.toEntity(owner)) }
    categories.forEach { database.categoryDao().insertCategory(it.toEntity(owner)) }
    transactions.chunked(500).forEach { some -> database.importDao().insertTransactions(some.map { it.toEntity(owner) }) }
    budgets.forEach { database.budgetDao().insertBudget(it.toEntity(owner)) }
    recurring.forEach { database.recurringTransactionDao().insert(it.toEntity(owner)) }
    debts.forEach { database.personDebtDao().insertDebt(it.toEntity(owner)) }
    debtPayments.forEach { database.personDebtDao().insertPayment(it.toEntity(owner)) }
    photos.forEach { database.attachmentDao().insert(it.toEntity(owner)) }
}

/**
 * Its entries as this app exports them, but from other wallets, so that an import finds nothing it knows. Transfers and
 * what belongs to debts are left out: in such a file they would be half an entry.
 */
fun TenYears.toCsv(): String = buildString {
    val names = (categories + DefaultCategories.getDefaultCategories()).associate { it.id to it.name }
    val walletNames = wallets.associate { it.id to "Old ${it.name}" }
    val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
    append("Date,Type,Amount,Category,Description,Wallet\n")
    for (entry in transactions) {
        if (entry.type == TransactionType.TRANSFER || entry.categoryId in SystemCategories.ids) continue
        val isIncome = entry.type == TransactionType.INCOME
        append(date.format(entry.timestamp)).append(',').append(entry.type).append(',')
        if (!isIncome) append('-')
        append(entry.amount.toPlainString()).append(",\"").append(names.getValue(entry.categoryId)).append("\",\"")
        append(entry.description).append("\",\"").append(walletNames[if (isIncome) entry.toWalletId else entry.fromWalletId]).append("\"\n")
    }
}
