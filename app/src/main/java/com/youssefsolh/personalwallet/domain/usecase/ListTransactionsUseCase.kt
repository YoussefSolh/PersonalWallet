package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionList
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.countedIn
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.isGoal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.util.TimeZone
import javax.inject.Inject

/**
 * Transactions the way every list shows them: with the names of their categories and wallets, in
 * calendar days, each day with its total. The list follows every change.
 */
class ListTransactionsUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val attachmentRepository: AttachmentRepository
) {
    /**
     * At most [limit] of them, the newest ones, or all.
     *
     * With a wallet in the [filter], everything is seen from that wallet: a transfer takes money
     * out of it or brings some in, and the totals are in its currency. With categories, only what is
     * in them counts, see [ListedTransaction.countedAmount].
     */
    suspend operator fun invoke(
        filter: TransactionFilter,
        limit: Int? = null,
        zone: TimeZone = TimeZone.getDefault()
    ): Flow<TransactionList> = combine(
        transactionRepository.search(filter, limit),
        categoryRepository.getAllCategoriesIncludingDeleted(),
        walletRepository.getAllWallets(),
        currencyRepository.getAllCurrencies(),
        attachmentRepository.observeRecordsWithPhotos()
    ) { transactions, categories, wallets, currencies, withPhotos ->
        ListBuilder(filter.walletId, filter.categoryIds, categories, wallets, currencies, withPhotos)
            .build(transactions, zone, hasMore = limit != null && transactions.size >= limit)
    }

    /** One of them, as a list of all wallets shows it. Null when it is not there any more. */
    suspend fun single(id: String): Flow<ListedTransaction?> = combine(
        // The newest one says that something about the transactions has changed, whichever it was
        transactionRepository.search(TransactionFilter(), limit = 1).map { transactionRepository.getTransactionById(id) },
        categoryRepository.getAllCategoriesIncludingDeleted(),
        walletRepository.getAllWallets(),
        currencyRepository.getAllCurrencies(),
        attachmentRepository.observeRecordsWithPhotos()
    ) { transaction, categories, wallets, currencies, withPhotos ->
        val builder = ListBuilder(ownWalletId = null, onlyCategories = emptySet(), categories, wallets, currencies, withPhotos)
        transaction?.let { builder.build(listOf(it), TimeZone.getDefault(), hasMore = false).rows.single() }
    }
}

private class ListBuilder(
    private val ownWalletId: String?,
    private val onlyCategories: Set<String>,
    categories: List<Category>,
    wallets: List<Wallet>,
    currencies: List<Currency>,
    private val idsWithPhotos: Set<String>
) {
    private val categories = categories.associateBy { it.id }
    private val wallets = wallets.associateBy { it.id }
    private val currencies = currencies.associateBy { it.code }
    private val defaultCurrency = currencies.firstOrNull { it.isDefault }

    fun build(transactions: List<Transaction>, zone: TimeZone, hasMore: Boolean): TransactionList {
        val byDay = transactions.groupBy { LocalDays.number(it.timestamp, zone) }
        val lastDay = byDay.keys.lastOrNull()
        return TransactionList(
            days = byDay.map { (day, ofThisDay) ->
                val rows = ofThisDay.map(::row)
                TransactionDay(
                    start = LocalDays.start(day, zone),
                    rows = rows,
                    // Earlier entries of the last day may still be missing
                    total = if (hasMore && day == lastDay) null else total(rows)
                )
            },
            unit = ownWalletId?.let { wallets[it]?.unit } ?: defaultCurrency?.unit ?: MoneyUnit(symbol = ""),
            hasMore = hasMore
        )
    }

    private fun row(transaction: Transaction): ListedTransaction {
        val from = wallets[transaction.fromWalletId]
        val to = wallets[transaction.toWalletId]
        val isTransfer = transaction.type == TransactionType.TRANSFER
        val seenFrom = seenFrom(transaction)
        val other = if (seenFrom == transaction.fromWalletId) to else from
        return ListedTransaction(
            item = TransactionWithCategory(
                transaction = transaction,
                category = categories[transaction.categoryId],
                currentWalletId = seenFrom.orEmpty(),
                unit = wallets[seenFrom]?.unit ?: unitOf(transaction.originalCurrency),
                otherWalletName = other?.name.takeIf { isTransfer },
                partCategories = transaction.parts.map { categories[it.categoryId] }
            ),
            fromWalletName = from?.name,
            toWalletName = to?.name,
            isFromGoal = from?.isGoal == true,
            isToGoal = to?.isGoal == true,
            arrivedUnit = to?.unit.takeIf {
                isTransfer && seenFrom == transaction.fromWalletId && to?.currency != currencyOf(from, transaction)
            },
            isInOrOut = !isTransfer || ownWalletId != null,
            hasPhoto = transaction.id in idsWithPhotos,
            countedAmount = transaction.parts.countedIn(onlyCategories, transaction.amount) { it }?.takeIf { it.compareTo(transaction.amount) != 0 }
        )
    }

    /** Without a wallet of its own the list looks from where the money left, or arrived if that wallet is gone. */
    private fun seenFrom(transaction: Transaction): String? = when {
        ownWalletId != null -> ownWalletId
        transaction.type == TransactionType.INCOME -> transaction.toWalletId
        transaction.fromWalletId !in wallets && transaction.toWalletId in wallets -> transaction.toWalletId
        else -> transaction.fromWalletId
    }

    private fun total(rows: List<ListedTransaction>): BigDecimal? {
        val counted = rows.filter { it.isInOrOut }.ifEmpty { return null }
        return counted.fold(BigDecimal.ZERO) { sum, row ->
            val amount = amountInListUnit(row.item) ?: return null
            if (row.item.isIncoming) sum + amount else sum - amount
        }
    }

    private fun amountInListUnit(item: TransactionWithCategory): BigDecimal? {
        val parts = item.transaction.parts
        if (ownWalletId != null) return parts.countedIn(onlyCategories, item.amountInWallet) { it }
        val code = currencyOf(wallets[item.currentWalletId], item.transaction)
        return defaultCurrency?.let { default ->
            parts.countedIn(onlyCategories, item.amountInWallet) { currencies[code]?.convert(it, default) }
        }
    }

    /** A wallet that was deleted is not known any more, but its transactions remember their currency. */
    private fun currencyOf(wallet: Wallet?, transaction: Transaction): String =
        wallet?.currency ?: transaction.originalCurrency

    private fun unitOf(code: String): MoneyUnit = currencies[code]?.unit ?: MoneyUnit.ofCode(code)
}
