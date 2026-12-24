package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ColumnNamesTest {

    private fun fields(vararg names: String): Map<ImportField, Int> = ColumnNames.assign(names.map { ColumnNames.fold(it) })

    @Test
    fun `words are the same whatever their accents, their case and the signs around them`() {
        assertThat("Catégorie".fold()).isEqualTo("CATEGORIE:".fold())
        assertThat("الفئة".fold()).isEqualTo("الفئه".fold())
        assertThat("إلى".fold()).isEqualTo("الى".fold())
        assertThat("Счёт".fold()).isEqualTo("счет".fold())
        assertThat("Food & Drinks".fold()).isEqualTo("food and drinks".fold())
        assertThat("🍜 Food".fold()).isEqualTo("food")
        assertThat("ट्रांसफ़र".fold()).isEqualTo("ट्रांसफर".fold())
        assertThat("जून".fold()).isNotEqualTo("जन".fold())
        assertThat("Konto ١٢".fold()).isEqualTo("konto 12")
        assertThat("  ".fold()).isEmpty()
    }

    @Test
    fun `no word stands for two fields`() {
        val all = ColumnNames.names.flatMap { (field, words) -> words.map { it to field } }
        assertThat(all.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }).isEmpty()
    }

    @Test
    fun `files of banks and apps in ten languages`() {
        val income = ImportField.MONEY_IN
        val expense = ImportField.MONEY_OUT
        val expected = mapOf(ImportField.DATE to 0, ImportField.DESCRIPTION to 1, expense to 2, income to 3, ImportField.BALANCE to 4)
        assertThat(fields("Date", "Description", "Debit", "Credit", "Balance")).isEqualTo(expected)
        assertThat(fields("Transaction Date", "Narration", "Withdrawal Amt.", "Deposit Amt.", "Closing Balance")).isEqualTo(expected)
        assertThat(fields("التاريخ", "البيان", "مدين", "دائن", "الرصيد")).isEqualTo(expected)
        assertThat(fields("Date", "Libellé", "Débit", "Crédit", "Solde")).isEqualTo(expected)
        assertThat(fields("Fecha", "Concepto", "Cargo", "Abono", "Saldo")).isEqualTo(expected)
        assertThat(fields("Data", "Histórico", "Débito", "Crédito", "Saldo")).isEqualTo(expected)
        assertThat(fields("Дата", "Описание", "Расход", "Приход", "Остаток")).isEqualTo(expected)
        assertThat(fields("Tanggal", "Keterangan", "Debet", "Kredit", "Saldo")).isEqualTo(expected)
        assertThat(fields("दिनांक", "विवरण", "निकासी", "जमा", "शेष")).isEqualTo(expected)
        assertThat(fields("তারিখ", "বিবরণ", "উত্তোলন", "জমা", "ব্যালেন্স")).isEqualTo(expected)
        assertThat(fields("交易日期", "摘要", "支出金额", "收入金额", "账户余额")).isEqualTo(expected)
    }

    @Test
    fun `longer names and names with a currency`() {
        assertThat(fields("Booking date", "Amount (EUR)", "Exchange rate", "Account type", "Account name", "Transaction ID", "金额(元)")).isEqualTo(
            mapOf(ImportField.DATE to 0, ImportField.AMOUNT to 1, ImportField.WALLET to 4)
        )
        assertThat(fields("Value date", "Date", "Payee", "Notes")).isEqualTo(
            mapOf(ImportField.DATE to 1, ImportField.DESCRIPTION to 2, ImportField.MORE_DESCRIPTION to 3)
        )
        assertThat(fields("Category 1", "Category 2")).isEqualTo(mapOf(ImportField.CATEGORY to 0, ImportField.SUBCATEGORY to 1))
        assertThat(ColumnNames.fold("(3)Item or Payee")).isEqualTo("item or payee")
        assertThat(ColumnNames.fold("(Date)")).isEqualTo("date")
    }

    @Test
    fun `the words of this app are known in every language`() {
        // Unit tests run in the folder of the app module
        val folders = File("src/main/res").listFiles { file -> File(file, "strings.xml").exists() }.orEmpty()
        assertThat(folders.size).isAtLeast(10)
        for (folder in folders) {
            val texts = Regex("<string name=\"(\\w+)\">(.*?)</string>").findAll(File(folder, "strings.xml").readText())
                .associate { it.groupValues[1] to it.groupValues[2] }
            fun kind(name: String) = texts[name]?.let { RowKinds.of(it) }
            fun rank(field: ImportField, name: String) = texts[name]?.let { ColumnNames.rank(field, it) }
            assertThat(folder.name to kind("type_income")).isEqualTo(folder.name to RowKind.INCOME)
            assertThat(folder.name to kind("type_expense")).isEqualTo(folder.name to RowKind.EXPENSE)
            assertThat(folder.name to kind("type_transfer")).isEqualTo(folder.name to RowKind.TRANSFER)
            assertThat(folder.name to kind("category_adjustment")).isEqualTo(folder.name to RowKind.BALANCE)
            assertThat(folder.name to rank(ImportField.AMOUNT, "transaction_amount_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.CATEGORY, "transaction_category_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.DESCRIPTION, "transaction_description_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.DATE, "transaction_date_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.TYPE, "transaction_type_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.CURRENCY, "wallet_currency_label")).isNotEqualTo(folder.name to null)
            assertThat(folder.name to rank(ImportField.WALLET, "wallet_title_fallback")).isNotEqualTo(folder.name to null)
        }
    }
}
