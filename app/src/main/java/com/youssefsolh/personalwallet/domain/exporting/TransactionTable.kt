package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.converted
import com.youssefsolh.personalwallet.domain.model.isSplit
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.model.withNote
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Transactions as rows, one for each. One in several categories has a row for each of its parts, with the
 * same id and only the amount of the part, so that sums by category are right. A transfer has both of its ends in it: the wallet it is seen
 * from, and next to it the other one with what changed there.
 *
 * So the balance of a wallet is what it started with, plus the amounts of all rows it is the wallet
 * of, plus the other amounts of all rows it is the other wallet of.
 *
 * The import of this app reads these rows again. It knows them by the names of their columns, see
 * OwnTables.
 */
class TransactionTable(
    /** With deleted ones: a transfer to one of them still says in which currency the money arrived. */
    wallets: List<Wallet>,
    private val decimals: DecimalsOf,
    private val walletNames: WalletNames,
    private val categoryNames: CategoryNames,
    private val words: ExportWords,
    /** Only these columns, or all of them. */
    columns: Collection<ExportColumn> = EVERYTHING,
    /** Null when the photos do not come along. */
    private val photoNames: PhotoNames? = null,
    /** With deleted ones. Empty for people without any, who need no column for them. */
    debitCards: List<DebitCard> = emptyList(),
    /** Whether a bill was shared with friends. Only then there is a column for what was paid for all. */
    hasSharedBills: Boolean = false
) {
    /** One end of a transaction: a wallet, and what changed in it. */
    private class End(val walletId: String?, val change: BigDecimal, val currency: String)

    private class Row(
        val transaction: Transaction,
        val own: End,
        val other: End?,
        val inDefault: BigDecimal?,
        /** What the row is about when it is not the whole transaction. */
        val part: TransactionPart? = null,
        val isFirst: Boolean = true
    ) {
        val categoryId: String get() = part?.categoryId ?: transaction.categoryId
    }

    private val wallets = wallets.associateBy { it.id }
    private val cardNames = debitCards.associate { it.id to it.name }

    private val hasNotes = ExportColumn.PART_NOTE in columns

    private val layout = TableLayout.of<Row> {
        column(ExportColumn.DATE) { ExportCell.Day(it.transaction.timestamp) }
        column(ExportColumn.TIME) { ExportCell.Time(it.transaction.timestamp) }
        column(ExportColumn.TYPE) { textCell(words.of(kindOf(it.transaction.type, it.transaction.categoryId))) }
        column(ExportColumn.WALLET) { nameOf(it.own) }
        column(ExportColumn.AMOUNT) { amountOf(it.own) }
        column(ExportColumn.CURRENCY) { textCell(it.own.currency) }
        column(ExportColumn.CATEGORY) { textCell(categoryOf(it.transaction, it.categoryId)) }
        column(ExportColumn.SUBCATEGORY) { textCell(categoryNames.sub(it.categoryId)) }
        column(ExportColumn.DESCRIPTION) { row ->
            // The short table has no column for the note
            textCell(withNote(descriptionOf(row.transaction), row.part?.description.orEmpty().takeUnless { hasNotes }.orEmpty()))
        }
        column(ExportColumn.OTHER_WALLET) { nameOf(it.other) }
        column(ExportColumn.OTHER_AMOUNT) { amountOf(it.other) }
        column(ExportColumn.OTHER_CURRENCY) { textCell(it.other?.currency.orEmpty()) }
        column(ExportColumn.AMOUNT_IN_DEFAULT) { row ->
            row.inDefault?.let { ExportCell.Number(it, decimals.of(row.transaction.defaultCurrency)) } ?: ExportCell.Empty
        }
        column(ExportColumn.DEFAULT_CURRENCY) { textCell(if (it.inDefault == null) "" else it.transaction.defaultCurrency) }
        column(ExportColumn.PART_NOTE) { textCell(it.part?.description.orEmpty()) }
        column(ExportColumn.TAGS) { textCell(it.transaction.tags.joinToString(", ")) }
        if (cardNames.isNotEmpty()) column(ExportColumn.DEBIT_CARD) { textCell(it.transaction.debitCardId?.let(cardNames::get).orEmpty()) }
        // Also only once, because it belongs to no single part
        if (hasSharedBills) {
            column(ExportColumn.SHARED_TOTAL) { row ->
                row.transaction.sharedTotal?.takeIf { row.isFirst }?.let { ExportCell.Number(it, decimals.of(row.own.currency)) } ?: ExportCell.Empty
            }
        }
        // Each picture stands there once, so the first row of a transaction has all of them
        if (photoNames != null) column(ExportColumn.PHOTOS) { textCell(if (it.isFirst) photosOf(it.transaction, photoNames) else "") }
        column(ExportColumn.ID) { textCell(it.transaction.id) }
    }.only(columns + ExportColumn.PHOTOS + ExportColumn.SHARED_TOTAL)

    val columns: List<ExportColumn> get() = layout.columns

    /**
     * Mostly one row, and one for each part of a transaction in several categories. They are seen from the wallet that the money left, unless [isInFile] says that only the other
     * one is what the table is about.
     */
    fun rows(transaction: Transaction, isInFile: (walletId: String) -> Boolean): List<List<ExportCell>> {
        val from = if (transaction.type == TransactionType.INCOME) null else fromEnd(transaction)
        val to = if (transaction.type == TransactionType.EXPENSE) null else toEnd(transaction)
        fun isShown(end: End?) = end?.walletId?.let(isInFile) == true
        val own = if (from == null || (to != null && isShown(to) && !isShown(from))) to else from
        checkNotNull(own) { "Every transaction has an end" }
        val inDefault = inDefault(transaction, from ?: own, own)
        if (!transaction.isSplit) return listOf(layout.row(Row(transaction, own, if (own === from) to else from, inDefault)))
        val worth = inDefault?.let { whole -> transaction.parts.converted { shareOf(whole, it, transaction) } }
        return transaction.parts.mapIndexed { index, part ->
            val change = if (own.change.signum() < 0) part.amount.negate() else part.amount
            layout.row(Row(transaction, End(own.walletId, change, own.currency), null, worth?.get(index), part, isFirst = index == 0))
        }
    }

    /** What a part of the amount was worth when all of it was worth [whole]. */
    private fun shareOf(whole: BigDecimal, amount: BigDecimal, transaction: Transaction): BigDecimal =
        if (amount.compareTo(transaction.amount) == 0) {
            whole
        } else {
            val places = maxOf(decimals.of(transaction.defaultCurrency), whole.scale())
            (whole * amount).divide(transaction.amount, places, RoundingMode.HALF_UP)
        }

    private fun fromEnd(transaction: Transaction) = End(
        walletId = transaction.fromWalletId,
        change = transaction.amount.negate(),
        // As everywhere in the app: what a debt is paid back with from a deleted wallet is in the currency it was lent in
        currency = wallets[transaction.fromWalletId]?.takeUnless { it.isDeleted }?.currency ?: transaction.originalCurrency
    )

    private fun toEnd(transaction: Transaction): End {
        // Rows from before the credited amount was stored credited the same amount
        val credited = transaction.destinationAmount?.takeIf { transaction.type == TransactionType.TRANSFER } ?: transaction.amount
        val isUnchanged = credited.compareTo(transaction.amount) == 0
        return End(
            walletId = transaction.toWalletId,
            change = credited,
            currency = wallets[transaction.toWalletId]?.currency ?: if (isUnchanged) transaction.originalCurrency else ""
        )
    }

    /** With the sign of what changed in the wallet. Null when there was no exchange rate on that day. */
    private fun inDefault(transaction: Transaction, source: End, own: End): BigDecimal? {
        val recorded = transaction.amountInDefaultCurrency.abs()
        val value = when {
            recorded.signum() != 0 -> recorded
            // The first versions did not record it
            source.currency == transaction.defaultCurrency -> transaction.amount
            else -> return null
        }
        return if (own.change.signum() < 0) value.negate() else value
    }

    private fun nameOf(end: End?): ExportCell = textCell(end?.walletId?.let(walletNames::of).orEmpty())

    private fun amountOf(end: End?): ExportCell =
        if (end == null) ExportCell.Empty else ExportCell.Number(end.change, decimals.of(end.currency))

    private fun descriptionOf(transaction: Transaction): String = transaction.userDescription.ifEmpty {
        if (transaction.isTransferFee) words.of(ExportWord.TRANSFER_FEE) else ""
    }

    /** A transfer has none. What kind of transfer it is stands there instead. */
    private fun categoryOf(transaction: Transaction, categoryId: String = transaction.categoryId): String =
        if (transaction.type == TransactionType.TRANSFER && transaction.isDebt) {
            words.of(if (transaction.debtSettled) ExportWord.SETTLED_TRANSFER_DEBT else ExportWord.OPEN_TRANSFER_DEBT)
        } else {
            categoryNames.main(categoryId)
        }

    private fun photosOf(transaction: Transaction, names: PhotoNames): String {
        val what = descriptionOf(transaction).ifEmpty { categoryNames.sub(transaction.categoryId) }.ifEmpty { categoryOf(transaction) }
        return names.of(transaction.id, transaction.timestamp, what).joinToString(", ")
    }

    companion object {
        val EVERYTHING: List<ExportColumn> = listOf(
            ExportColumn.DATE, ExportColumn.TIME, ExportColumn.TYPE, ExportColumn.WALLET, ExportColumn.AMOUNT, ExportColumn.CURRENCY,
            ExportColumn.CATEGORY, ExportColumn.SUBCATEGORY, ExportColumn.DESCRIPTION,
            ExportColumn.OTHER_WALLET, ExportColumn.OTHER_AMOUNT, ExportColumn.OTHER_CURRENCY,
            ExportColumn.AMOUNT_IN_DEFAULT, ExportColumn.DEFAULT_CURRENCY, ExportColumn.PART_NOTE, ExportColumn.TAGS, ExportColumn.DEBIT_CARD
        )

        /** For the short table of one wallet. */
        val BASIC: List<ExportColumn> = listOf(
            ExportColumn.DATE, ExportColumn.TYPE, ExportColumn.WALLET, ExportColumn.AMOUNT, ExportColumn.CURRENCY,
            ExportColumn.CATEGORY, ExportColumn.SUBCATEGORY, ExportColumn.DESCRIPTION, ExportColumn.TAGS
        )

        /**
         * The word for a transaction. Corrected balances and money that was lent, borrowed or put into a circle are told apart from
         * income and spending, so that a sum over one word is the number that the app's reports have.
         */
        fun kindOf(type: TransactionType, categoryId: String): ExportWord = when {
            type == TransactionType.TRANSFER -> ExportWord.TRANSFER
            categoryId in SystemCategories.bookedElsewhereIds -> ExportWord.DEBT
            categoryId in SystemCategories.notInReports -> ExportWord.ADJUSTMENT
            type == TransactionType.INCOME -> ExportWord.INCOME
            else -> ExportWord.EXPENSE
        }
    }
}

/** How many decimals amounts are written with, also in a currency that the app does not have any more. */
class DecimalsOf(currencies: List<Currency>) {
    private val known = currencies.associateTo(HashMap()) { it.code to it.decimals }

    fun of(currency: String): Int = known.getOrPut(currency) { CurrencyDecimals.of(currency) }
}
