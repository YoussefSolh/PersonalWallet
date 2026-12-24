package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.util.forSearch

/** What a filter means, said another way than in the database's query, which is compared with it. */
fun TransactionFilter.matches(transaction: Transaction): Boolean =
    (text.isEmpty() || transaction.categoryId in textCategoryIds || transaction.description.forSearch().contains(text.forSearch())) &&
        (type == null || transaction.type == type) &&
        (walletId == null || transaction.fromWalletId == walletId || transaction.toWalletId == walletId) &&
        (categoryIds.isEmpty() || transaction.categoryId in categoryIds) &&
        transaction.timestamp in (start ?: Long.MIN_VALUE)..(end ?: Long.MAX_VALUE) &&
        (!onlyInReports || transaction.categoryId !in SystemCategories.notInReports)
