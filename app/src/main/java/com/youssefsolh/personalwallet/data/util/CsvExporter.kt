package com.youssefsolh.personalwallet.data.util

import android.net.Uri
import com.youssefsolh.personalwallet.data.exporting.CsvTableWriter
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.domain.exporting.CategoryNames
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.DecimalsOf
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportRepository
import com.youssefsolh.personalwallet.domain.exporting.ExportWord
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.domain.exporting.TransactionTable
import com.youssefsolh.personalwallet.domain.exporting.WalletNames
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Writes a wallet's transactions to a CSV file that can be shared with another app. It has the
 * columns of the table with all transactions, or with [export]'s "detailed" off the most important
 * of them. Transfers are seen from this wallet, so its amounts add up to what changed in it.
 */
@Singleton
class CsvExporter @Inject constructor(
    private val folder: ExportFolder,
    private val exportRepository: ExportRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val debitCardRepository: DebitCardRepository,
    // Asked for each time, because the language can change
    private val words: Provider<ExportWords>
) {
    /** Returns a content URI for the new file. Safe to call from the main thread. */
    suspend fun export(rows: List<TransactionWithCategory>, walletName: String, detailed: Boolean): Result<Uri> = resultOf {
        val words = words.get()
        val table = table(words, if (detailed) TransactionTable.EVERYTHING + ExportColumn.ID else TransactionTable.BASIC)
        val file = folder.create(CsvFormat.fileName(walletName, detailed, System.currentTimeMillis())) { out ->
            val writer = out.bufferedWriter()
            val csv = CsvTableWriter(writer, CsvStyle.of(Locale.getDefault(Locale.Category.FORMAT)))
            csv.addHeadings(table.columns.map(words::of))
            rows.forEach { row -> table.rows(row.transaction) { walletId -> walletId == row.currentWalletId }.forEach(csv::addRow) }
            writer.flush()
        }
        folder.addressOf(file)
    }

    private suspend fun table(words: ExportWords, columns: List<ExportColumn>): TransactionTable {
        val wallets = exportRepository.getWalletsEvenIfDeleted()
        return TransactionTable(
            wallets = wallets,
            decimals = DecimalsOf(currencyRepository.getAllCurrencies().first()),
            walletNames = WalletNames(wallets, words.of(ExportWord.DELETED_WALLET)),
            categoryNames = CategoryNames(categoryRepository.getAllCategoriesIncludingDeleted().first(), words),
            words = words,
            columns = columns,
            debitCards = debitCardRepository.getAllIncludingDeleted().first()
        )
    }

    /** Clears away exported files that nobody needs any more, those with all tables included. */
    suspend fun deleteOld() = folder.deleteOld()

    fun deleteAll() = folder.deleteAll()
}
