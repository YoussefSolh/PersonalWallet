package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal
import org.junit.Test

class TransactionTableTest {

    private val wallets = listOf(
        Wallet(id = "cash", name = "Cash", balance = BigDecimal.ZERO, currency = "USD"),
        Wallet(id = "trip", name = "Trip", balance = BigDecimal.ZERO, currency = "EUR"),
        Wallet(id = "old", name = "Old account", balance = BigDecimal.ZERO, currency = "KWD", isDeleted = true)
    )
    private val currencies = listOf(
        Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true), Currency(code = "EUR", name = "Euro", symbol = "€")
    )
    private val categories = SystemCategories.all() + listOf(
        Category("car", "Car", "x", "#000000", TransactionType.EXPENSE),
        Category("fuel", "Fuel", "x", "#000000", TransactionType.EXPENSE, parentId = "car")
    )

    private fun table(columns: List<ExportColumn> = TransactionTable.EVERYTHING, photos: PhotoNames? = null) = TransactionTable(
        wallets, DecimalsOf(currencies), WalletNames(wallets, "Deleted wallet"), CategoryNames(categories, PlainWords), PlainWords, columns, photos
    )

    private fun transaction(
        type: TransactionType,
        amount: String,
        from: String? = null,
        to: String? = null,
        arrived: String? = null,
        category: String = "fuel",
        description: String = "",
        currency: String = "USD",
        inDefault: String = amount
    ) = Transaction(
        id = "t", amount = BigDecimal(amount), type = type, description = description, categoryId = category, fromWalletId = from, toWalletId = to,
        timestamp = 5L, originalCurrency = currency, defaultCurrency = "USD", amountInDefaultCurrency = BigDecimal(inDefault),
        destinationAmount = arrived?.let { BigDecimal(it) }
    )

    /** What stands in the row, by column and without the empty ones. */
    private fun row(transaction: Transaction, table: TransactionTable = table(), isInFile: (String) -> Boolean = { it == "cash" || it == "trip" }): Map<ExportColumn, String> =
        table.columns.zip(table.rows(transaction, isInFile).single().plain()).filter { it.second.isNotEmpty() }.toMap()

    @Test
    fun `an expense has a minus, its main category and its subcategory`() {
        val row = row(transaction(TransactionType.EXPENSE, "12.5", from = "cash", description = "Full tank"))
        assertThat(row).containsExactly(
            ExportColumn.DATE, "day 5", ExportColumn.TIME, "time 5", ExportColumn.TYPE, "EXPENSE", ExportColumn.WALLET, "Cash",
            ExportColumn.AMOUNT, "-12.50", ExportColumn.CURRENCY, "USD", ExportColumn.CATEGORY, "Car", ExportColumn.SUBCATEGORY, "Fuel",
            ExportColumn.DESCRIPTION, "Full tank", ExportColumn.AMOUNT_IN_DEFAULT, "-12.50", ExportColumn.DEFAULT_CURRENCY, "USD"
        )
    }

    @Test
    fun `an income has none, and is worth what it was on its day`() {
        val row = row(transaction(TransactionType.INCOME, "80", to = "trip", category = "car", currency = "EUR", inDefault = "100"))
        assertThat(row[ExportColumn.TYPE]).isEqualTo("INCOME")
        assertThat(row[ExportColumn.WALLET]).isEqualTo("Trip")
        assertThat(row[ExportColumn.AMOUNT] to row[ExportColumn.CURRENCY]).isEqualTo("80.00" to "EUR")
        assertThat(row[ExportColumn.AMOUNT_IN_DEFAULT] to row[ExportColumn.DEFAULT_CURRENCY]).isEqualTo("100.00" to "USD")
        assertThat(row).doesNotContainKey(ExportColumn.SUBCATEGORY)
    }

    private val transfer = transaction(TransactionType.TRANSFER, "50", from = "cash", to = "trip", arrived = "46.2", category = SystemCategories.TRANSFER)
    private fun Map<ExportColumn, String>.ends() = listOf(
        ExportColumn.WALLET, ExportColumn.AMOUNT, ExportColumn.CURRENCY, ExportColumn.OTHER_WALLET, ExportColumn.OTHER_AMOUNT, ExportColumn.OTHER_CURRENCY,
        ExportColumn.AMOUNT_IN_DEFAULT
    ).map { this[it] }

    @Test
    fun `a transfer has both of its ends, seen from the wallet that the money left`() {
        val row = row(transfer)
        assertThat(row.ends()).containsExactly("Cash", "-50.00", "USD", "Trip", "46.20", "EUR", "-50.00").inOrder()
        assertThat(row[ExportColumn.TYPE] to row[ExportColumn.CATEGORY]).isEqualTo("TRANSFER" to "Transfer")
    }

    @Test
    fun `when the file is only about the wallet the money reached, the transfer is seen from there`() {
        assertThat(row(transfer) { it == "trip" }.ends()).containsExactly("Trip", "46.20", "EUR", "Cash", "-50.00", "USD", "50.00").inOrder()
        // The same with a wallet that was deleted. It keeps its name, and the money its currency
        val fromOld = transfer.copy(fromWalletId = "old", originalCurrency = "KWD")
        assertThat(row(fromOld).ends()).containsExactly("Trip", "46.20", "EUR", "Old account", "-50.000", "KWD", "50.00").inOrder()
        val betweenOthers = transfer.copy(fromWalletId = "old", toWalletId = "older", originalCurrency = "KWD")
        assertThat(row(betweenOthers).ends().take(4)).containsExactly("Old account", "-50.000", "KWD", "Deleted wallet").inOrder()
    }

    @Test
    fun `what comes back from a deleted wallet is in the currency it was lent in`() {
        val settlement = transfer.copy(
            fromWalletId = "old", toWalletId = "cash", destinationAmount = BigDecimal("50"), categoryId = SystemCategories.SETTLEMENT
        )
        assertThat(row(settlement).ends()).containsExactly("Cash", "50.00", "USD", "Old account", "-50.00", "USD", "50.00").inOrder()
    }

    @Test
    fun `of a wallet that left no trace only the certain things are written`() {
        // What arrived is another number, so it was in another currency, and nobody knows which
        val unknown = row(transfer.copy(toWalletId = "gone"))
        assertThat(unknown.ends()).containsExactly("Cash", "-50.00", "USD", "Deleted wallet", "46.20", null, "-50.00").inOrder()
        val same = row(transfer.copy(toWalletId = "gone", destinationAmount = BigDecimal("50.00")))
        assertThat(same[ExportColumn.OTHER_CURRENCY]).isEqualTo("USD")
        // The first versions stored nothing about what arrived
        val old = row(transfer.copy(destinationAmount = null, toWalletId = "cash", fromWalletId = "older"))
        assertThat(old.ends()).containsExactly("Cash", "50.00", "USD", "Deleted wallet", "-50.00", "USD", "50.00").inOrder()
    }

    @Test
    fun `what reports leave out has a kind of its own`() {
        fun kind(type: TransactionType, category: String) = row(transaction(type, "1", from = "cash", to = "cash", category = category))[ExportColumn.TYPE]
        assertThat(kind(TransactionType.EXPENSE, SystemCategories.ADJUSTMENT_EXPENSE)).isEqualTo("ADJUSTMENT")
        assertThat(kind(TransactionType.INCOME, SystemCategories.ADJUSTMENT_INCOME)).isEqualTo("ADJUSTMENT")
        for (id in SystemCategories.bookedElsewhereIds) assertThat(kind(TransactionType.INCOME, id)).isEqualTo("DEBT")
        assertThat(kind(TransactionType.TRANSFER, SystemCategories.SETTLEMENT)).isEqualTo("TRANSFER")
        assertThat(kind(TransactionType.EXPENSE, "gone")).isEqualTo("EXPENSE")
    }

    @Test
    fun `a transfer that is a debt says so, and so does the one that settles it`() {
        assertThat(row(transfer.copy(isDebt = true))[ExportColumn.CATEGORY]).isEqualTo("OPEN_TRANSFER_DEBT")
        assertThat(row(transfer.copy(isDebt = true, debtSettled = true))[ExportColumn.CATEGORY]).isEqualTo("SETTLED_TRANSFER_DEBT")
        val settlement = row(transfer.copy(categoryId = SystemCategories.SETTLEMENT, description = "Debt Settlement: Rent"))
        assertThat(settlement[ExportColumn.CATEGORY] to settlement[ExportColumn.DESCRIPTION]).isEqualTo("Debt settlement" to "Rent")
    }

    @Test
    fun `the fee of a transfer says what it is, because nobody has written it`() {
        val fee = transaction(TransactionType.EXPENSE, "1.5", from = "cash").copy(relatedTransactionId = "moved")
        assertThat(row(fee)[ExportColumn.DESCRIPTION]).isEqualTo("TRANSFER_FEE")
        assertThat(row(fee.copy(description = "Express"))[ExportColumn.DESCRIPTION]).isEqualTo("Express")
        assertThat(row(fee.copy(relatedTransactionId = null))).doesNotContainKey(ExportColumn.DESCRIPTION)
    }

    @Test
    fun `without a rate on its day nobody knows what it was worth`() {
        val euros = transaction(TransactionType.EXPENSE, "5", from = "trip", currency = "EUR", inDefault = "0")
        assertThat(row(euros)).doesNotContainKey(ExportColumn.AMOUNT_IN_DEFAULT)
        assertThat(row(euros)).doesNotContainKey(ExportColumn.DEFAULT_CURRENCY)
        // In one and the same currency no rate is needed. The first versions did not store it
        val dollars = transaction(TransactionType.EXPENSE, "5", from = "cash", inDefault = "0.0")
        assertThat(row(dollars)[ExportColumn.AMOUNT_IN_DEFAULT]).isEqualTo("-5.00")
    }

    @Test
    fun `an amount is never rounded`() {
        assertThat(row(transaction(TransactionType.EXPENSE, "1.255", from = "cash"))[ExportColumn.AMOUNT]).isEqualTo("-1.255")
        assertThat(row(transaction(TransactionType.EXPENSE, "1E+3", from = "cash"))[ExportColumn.AMOUNT]).isEqualTo("-1000.00")
    }

    @Test
    fun `the short table of one wallet and the detailed one`() {
        val short = table(TransactionTable.BASIC)
        assertThat(short.columns).isEqualTo(TransactionTable.BASIC)
        assertThat(row(transfer, short) { it == "trip" }.keys)
            .containsExactly(ExportColumn.DATE, ExportColumn.TYPE, ExportColumn.WALLET, ExportColumn.AMOUNT, ExportColumn.CURRENCY, ExportColumn.CATEGORY)
        val detailed = table(TransactionTable.EVERYTHING + ExportColumn.ID)
        // Somebody without a debit card needs no column for it
        assertThat(detailed.columns).isEqualTo(TransactionTable.EVERYTHING - ExportColumn.DEBIT_CARD + ExportColumn.ID)
        assertThat(row(transfer, detailed)[ExportColumn.ID]).isEqualTo("t")
        // Nothing is said about photos where none come along
        assertThat(table().columns).doesNotContain(ExportColumn.PHOTOS)
    }

    @Test
    fun `the names of the photos stand next to the transaction`() {
        fun photo(id: String, recordId: String) = Attachment(id, recordId, "$id.photo", "key", "sum", 1L, createdAt = 1L)
        val names = PhotoNames(listOf(photo("a", "t"), photo("b", "t"), photo("c", "other")), java.util.TimeZone.getTimeZone("UTC"))
        val table = table(photos = names)
        assertThat(table.columns.last()).isEqualTo(ExportColumn.PHOTOS)
        // Without a description the category tells what it was
        assertThat(row(transaction(TransactionType.EXPENSE, "5", from = "cash"), table)[ExportColumn.PHOTOS])
            .isEqualTo("1970-01-01 Fuel.jpg, 1970-01-01 Fuel 2.jpg")
        assertThat(names.named.keys).hasSize(2)
    }

    @Test
    fun `a split transaction has a row for each part, and together they are the whole`() {
        val receipt = transaction(TransactionType.EXPENSE, "3.00", from = "trip", description = "Market", currency = "EUR", inDefault = "1.00").copy(
            categoryId = "car",
            parts = listOf(
                TransactionPart("car", BigDecimal("1.00")), TransactionPart("fuel", BigDecimal("1.00"), "Can"), TransactionPart("car", BigDecimal("1.00"))
            )
        )
        val table = table()
        val rows = table.rows(receipt) { true }.map { table.columns.zip(it.plain()).toMap() }
        assertThat(rows.map { it[ExportColumn.AMOUNT] }).containsExactly("-1.00", "-1.00", "-1.00")
        // A third of a dollar each, without a cent getting lost
        assertThat(rows.map { it[ExportColumn.AMOUNT_IN_DEFAULT] }).containsExactly("-0.33", "-0.34", "-0.33").inOrder()
        assertThat(rows.map { it[ExportColumn.CATEGORY] + ">" + it[ExportColumn.SUBCATEGORY] }).containsExactly("Car>", "Car>Fuel", "Car>").inOrder()
        assertThat(rows.map { it[ExportColumn.DESCRIPTION] + "|" + it[ExportColumn.PART_NOTE] }).containsExactly("Market|", "Market|Can", "Market|").inOrder()

        val short = table(TransactionTable.BASIC)
        val inShort = short.rows(receipt) { true }.map { short.columns.zip(it.plain()).toMap() }
        assertThat(inShort.map { it[ExportColumn.DESCRIPTION] }).containsExactly("Market", "Market – Can", "Market").inOrder()
    }
}
