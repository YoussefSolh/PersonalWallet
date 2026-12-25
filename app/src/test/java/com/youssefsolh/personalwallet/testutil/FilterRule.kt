package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.util.forSearch

/** What a filter means, said another way than in the database's query, which is compared with it. */
fun TransactionFilter.matches(transaction: Transaction): Boolean =
    (text.isEmpty() || transaction.shares.any { it.categoryId in textCategoryIds } || (textNamesFees && transaction.isTransferFee) ||
        (transaction.parts.map { it.description } + transaction.description).any { it.forSearch().contains(text.forSearch()) } ||
        transaction.tags.any { it.forSearch().contains(text.removePrefix("#").forSearch()) }) &&
        (tagSpellings.isEmpty() || transaction.tags.any { it in tagSpellings }) &&
        (debitCardId == null || transaction.debitCardId == debitCardId) &&
        (type == null || transaction.type == type) &&
        (walletId == null || transaction.fromWalletId == walletId || transaction.toWalletId == walletId) &&
        (categoryIds.isEmpty() || transaction.shares.any { it.categoryId in categoryIds }) &&
        transaction.timestamp in (start ?: Long.MIN_VALUE)..(end ?: Long.MAX_VALUE) &&
        (!onlyInReports || transaction.categoryId !in SystemCategories.notInReports) &&
        (isChecked == null || transaction.isChecked == isChecked) &&
        (!transaction.isChecked || transaction.updatedAt >= (uncheckedSince ?: Long.MIN_VALUE)) &&
        transaction.updatedAt >= (deletedSince ?: Long.MIN_VALUE)
