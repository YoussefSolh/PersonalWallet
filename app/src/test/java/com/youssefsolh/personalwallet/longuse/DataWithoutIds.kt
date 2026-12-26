package com.youssefsolh.personalwallet.longuse

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Category

/**
 * The same data gets other ids with every restore. This says what is in a backup without them: in
 * the place of an id stands what it refers to. Two backups with the same lines hold the same data.
 *
 * Wallets and categories are told apart by their names, so these must not repeat.
 */
fun BackupData.withoutIds(): List<String> {
    val categoriesById = categories.associateBy { it.id }
    val names = mutableMapOf<String, String>()
    wallets.forEach { names[it.id] = "[wallet ${it.name}]" }
    categories.filterNot { it.isDefault }.forEach { names[it.id] = "[category ${it.name}]" }
    transactions.forEach { names[it.id] = "[entry ${it.createdAt} ${it.amount} ${it.description}]" }
    personDebts.forEach { names[it.id] = "[debt ${it.createdAt} ${it.person}]" }
    debitCards.forEach { names[it.id] = "[debit card ${it.createdAt} ${it.name}]" }
    recurring.forEach { names[it.id] = "[rule ${it.createdAt} ${it.amount} ${it.description}]" }
    circles.forEach { names[it.id] = "[circle ${it.createdAt} ${it.name}]" }
    circleMembers.forEach { names[it.id] = "[share ${it.createdAt} ${it.name} ${it.place}]" }
    loans.forEach { names[it.id] = "[loan ${it.createdAt} ${it.name}]" }
    belongings.forEach { names[it.id] = "[belonging ${it.createdAt} ${it.name}]" }
    fun name(id: String?): String = names[id] ?: "[$id]"
    /** Nothing at all where the record is gone: a restore leaves such a link out. */
    fun link(id: String?): String = names[id].orEmpty()
    fun main(category: Category): String = name(category.parentId?.takeIf { it in categoriesById })

    return (
        // How a currency is written is the phone's own affair, see currenciesAsText
        wallets.map { it.copy(id = "", currencySymbol = "", currencyDecimals = 0).toString() } +
            categories.filterNot { it.isDefault }.map { it.copy(id = "", parentId = null).toString() + main(it) } +
            transactions.map {
                it.copy(
                    id = "", categoryId = "", fromWalletId = null, toWalletId = null, relatedTransactionId = null, debitCardId = null,
                    parts = it.parts.map { part -> part.copy(categoryId = name(part.categoryId)) }
                ).toString() +
                    listOf(it.categoryId, it.fromWalletId, it.toWalletId, it.relatedTransactionId, it.debitCardId).map(::name)
            } +
            budgets.map { it.copy(id = "", categoryId = "").toString() + name(it.categoryId) } +
            recurring.map {
                it.copy(id = "", categoryId = "", fromWalletId = null, toWalletId = null, debitCardId = null).toString() +
                    listOf(it.categoryId, it.fromWalletId, it.toWalletId, it.debitCardId).map(::name)
            } +
            personDebts.map { it.copy(id = "", transactionId = null, expenseId = null).toString() + name(it.transactionId) + link(it.expenseId) } +
            debtPayments.map { it.copy(id = "", debtId = "", transactionId = null, setOffId = null).toString() + name(it.debtId) + name(it.transactionId) + (it.setOffId != null) } +
            attachments.map { it.copy(id = "", recordId = "").toString() + name(it.recordId) } +
            debitCards.map { it.copy(id = "", walletId = "").toString() + name(it.walletId) } +
            circles.map { it.copy(id = "", walletId = null).toString() + link(it.walletId) } +
            circleMembers.map { it.copy(id = "", circleId = "").toString() + name(it.circleId) } +
            circlePayments.map {
                it.copy(id = "", circleId = "", memberId = "", transactionId = null).toString() + name(it.circleId) + name(it.memberId) + link(it.transactionId)
            } +
            loans.map {
                it.copy(id = "", walletId = null, recurringId = null, receivedTransactionId = null).toString() +
                    listOf(it.walletId, it.recurringId, it.receivedTransactionId).map(::link)
            } +
            loanPayments.map {
                it.copy(id = "", loanId = "", transactionId = null, interestTransactionId = null).toString() + name(it.loanId) +
                    link(it.transactionId) + link(it.interestTransactionId)
            } +
            belongings.map { it.copy(id = "").toString() } +
            belongingValues.map { it.copy(id = "", belongingId = "").toString() + name(it.belongingId) }
        ).sorted()
}

/** The currencies as well, for comparing with an app that had none before. */
fun BackupData.currenciesAsText(): List<String> =
    currencies.map {
        it.copy(exchangeRateToDefault = it.exchangeRateToDefault.stripTrailingZeros(), secondRate = it.secondRate?.stripTrailingZeros()).toString()
    }.sorted()
