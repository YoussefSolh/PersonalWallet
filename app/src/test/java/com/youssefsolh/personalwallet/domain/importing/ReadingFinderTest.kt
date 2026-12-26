package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.finder
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.lines
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.read
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.table
import org.junit.Test
import java.util.Locale

/** Files that no known app has written: from banks, and tables people made themselves. */
class ReadingFinderTest {

    private fun tableOf(text: String) = CsvTable.read(text.trimIndent())
    private fun lines(text: String): List<String> = lines(read(tableOf(text)))

    @Test
    fun `an Arabic bank file with titles above, two amount columns and a total below`() {
        val table = table("bank_ar.csv")
        val reading = finder(table).find()
        assertThat(reading.app).isNull()
        assertThat(reading.isSure).isTrue()
        assertThat(table.line(reading.headerRow!!)).isEqualTo(6)
        val content = read(table)
        assertThat(lines(content)).containsExactly(
            "2026-06-16 EXPENSE 1142.50 USD | مقهى الزاوية",
            "2026-06-17 INCOME 12000.00 USD | راتب شهر يونيو",
            "2026-06-18 EXPENSE 215.00 USD | فاتورة الكهرباء",
            "2026-06-19 EXPENSE 500.00 USD | سحب من الصراف الآلي"
        ).inOrder()
        assertThat(content.unreadable.map { it.line to it.problem }).containsExactly(11 to RowProblem.BAD_DATE)
        assertThat(content.balances.values.single().toPlainString()).isEqualTo("24142.20")
    }

    @Test
    fun `a Russian bank file with spaces between thousands`() {
        assertThat(lines(read("bank_ru.csv"))).containsExactly(
            "2026-02-05 18:01 EXPENSE 1234.56 RUB | Продукты | Магазин у дома",
            "2026-02-03 09:10 INCOME 85000.00 RUB | Доход | Зарплата",
            "2026-02-01 EXPENSE 560.00 RUB | Здоровье | АПТЕКА №1"
        ).inOrder()
    }

    @Test
    fun `a French bank file whose debits have a minus of their own`() {
        assertThat(lines(read("bank_fr.csv"))).containsExactly(
            "2026-01-05 EXPENSE 4.50 USD | CB CAFÉ DE LA PLACE",
            "2026-01-07 INCOME 2150.00 USD | VIREMENT SALAIRE",
            "2026-01-22 EXPENSE 81.20 USD | PRÉLÈVEMENT ÉLECTRICITÉ"
        ).inOrder()
    }

    @Test
    fun `an American bank file, newest first, with words for the type that mean nothing here`() {
        val content = read("bank_us.csv")
        assertThat(lines(content)).containsExactly(
            "2026-01-22 EXPENSE 4.75 USD | COFFEE ROASTERS SEATTLE WA",
            "2026-01-20 INCOME 1500.00 USD | PAYROLL",
            "2026-01-05 EXPENSE 900.00 USD | RENT"
        ).inOrder()
        assertThat(content.unknownTypes).isEmpty()
        assertThat(content.balances.values.single().toPlainString()).isEqualTo("1240.10")
    }

    @Test
    fun `a Chinese bank file with dates in one piece`() {
        val content = read("bank_zh.csv")
        assertThat(lines(content)).containsExactly(
            "2026-03-05 EXPENSE 86.50 USD | 超市购物",
            "2026-03-04 INCOME 1000.00 USD | 工资收入",
            "2026-03-03 EXPENSE 50.00 USD | 地铁充值",
            "2026-03-02 EXPENSE 12.00 USD | 水果店铺",
            "2026-03-01 EXPENSE 8.00 USD | 早餐面包"
        ).inOrder()
        assertThat(content.balances.values.single().toPlainString()).isEqualTo("913.50")
    }

    @Test
    fun `a list of spending without any minus`() {
        val reading = finder(table("spending_list.csv")).find()
        assertThat(reading.plainIsExpense).isTrue()
        assertThat(lines(read("spending_list.csv"))).containsExactly(
            "2026-01-03 EXPENSE 18 USD | Haircut", "2026-01-04 EXPENSE 11.5 USD | Cinema", "2026-02-01 EXPENSE 25 USD | Flowers"
        ).inOrder()
    }

    @Test
    fun `no names at all`() {
        assertThat(lines("05.01.2026;Bakery;-3,20;996,80\n06.01.2026;Salary;1.500,00;2.496,80\n17.01.2026;Rent;-800,00;1.696,80\n")).containsExactly(
            "2026-01-05 EXPENSE 3.20 USD | Bakery", "2026-01-06 INCOME 1500.00 USD | Salary", "2026-01-17 EXPENSE 800.00 USD | Rent"
        ).inOrder()
    }

    @Test
    fun `names in a language the app does not know`() {
        val table = tableOf("Buchungstag;Verwendungszweck;Betrag;Währung\n16.06.2026;Bäckerei am Markt;-1.234,56;EUR\n17.06.2026;Gehalt Juni;3.450,00;EUR\n")
        val finder = finder(table)
        val reading = finder.find()
        assertThat(reading.headerRow).isEqualTo(0)
        assertThat(finder.columnNames(reading)).containsExactly("Buchungstag", "Verwendungszweck", "Betrag", "Währung").inOrder()
        assertThat(lines(read(table))).containsExactly(
            "2026-06-16 EXPENSE 1234.56 EUR | Bäckerei am Markt", "2026-06-17 INCOME 3450.00 EUR | Gehalt Juni"
        ).inOrder()
    }

    @Test
    fun `a type column in place of a minus`() {
        val table = tableOf("Fecha,Tipo,Importe,Categoría,Cuenta,Nota\n15/01/2026,Gasto,25,Comida,Efectivo,Pan\n16/01/2026,Ingreso,1000,Sueldo,Banco,\n17/01/2026,Transferencia,50,,Banco,\n")
        val reading = finder(table).find()
        val content = read(table, reading)
        // Nothing says which way it went. Before, it counted as income
        assertThat(content.unknownTypes).containsExactly("Transferencia")
        assertThat(content.unreadable.map { it.problem }).containsExactly(RowProblem.UNKNOWN_TYPE)
        assertThat(lines(read(table, reading.copy(typeWords = mapOf("Transferencia" to RowKind.EXPENSE))))).containsExactly(
            "2026-01-15 EXPENSE 25 USD Efectivo | Comida | Pan",
            "2026-01-16 INCOME 1000 USD Banco | Sueldo",
            "2026-01-17 EXPENSE 50 USD Banco"
        ).inOrder()
    }

    @Test
    fun `words for the type that have to be explained`() {
        val table = tableOf("Date,What,How much,S/H\n15/01/2026,Bread,3,S\n16/01/2026,Wages,1000,H\n17/01/2026,Tea,2,S\n")
        val finder = finder(table)
        val columns = mapOf(ImportField.DATE to 0, ImportField.DESCRIPTION to 1, ImportField.AMOUNT to 2, ImportField.TYPE to 3)
        val reading = finder.withColumns(finder.find(), columns)
        val content = read(table, reading)
        assertThat(content.unknownTypes).containsExactly("S", "H").inOrder()
        assertThat(content.entries).isEmpty()
        assertThat(content.unreadable.map { it.problem }.toSet()).containsExactly(RowProblem.UNKNOWN_TYPE)

        val explained = reading.copy(typeWords = mapOf("S" to RowKind.EXPENSE, "H" to RowKind.INCOME))
        assertThat(lines(read(table, explained))).containsExactly(
            "2026-01-15 EXPENSE 3 USD | Bread", "2026-01-16 INCOME 1000 USD | Wages", "2026-01-17 EXPENSE 2 USD | Tea"
        ).inOrder()
        val without = reading.copy(typeWords = mapOf("S" to RowKind.EXPENSE, "H" to RowKind.LEFT_OUT))
        assertThat(lines(read(table, without))).hasSize(2)
    }

    @Test
    fun `a transfer in one row, and the account of somebody else that is none`() {
        assertThat(
            lines("Date,Amount,From account,To account\n15/01/2026,50,Bank,Cash\n16/01/2026,20,Cash,Bank\n17/01/2026,7,Cash,\n")
        ).containsExactly(
            "2026-01-15 TRANSFER 50 USD Bank -> Cash", "2026-01-16 TRANSFER 20 USD Cash -> Bank", "2026-01-17 EXPENSE 7 USD Cash"
        ).inOrder()
        assertThat(
            lines("Date,Amount,Account,To account,Purpose\n15/01/2026,-50,DE01,DE99,Rent\n16/01/2026,-20,DE01,DE77,Gift\n")
        ).containsExactly("2026-01-15 EXPENSE 50 USD DE01 | Rent", "2026-01-16 EXPENSE 20 USD DE01 | Gift").inOrder()
    }

    @Test
    fun `the currency is in a column, in its name, or next to the amounts`() {
        assertThat(finder(tableOf("Date,Text,Amount (EUR)\n15/01/2026,Tea,5\n")).find().currency).isEqualTo("EUR")
        assertThat(finder(tableOf("Date;Text;Amount\n15/01/2026;Tea;-5,00 €\n")).find().currency).isEqualTo("EUR")
        assertThat(finder(tableOf("Date,Text,Amount\n15/01/2026,Tea,$5\n"), currency = "CAD").find().currency).isEqualTo("CAD")
        assertThat(finder(tableOf("Date,Text,Amount\n15/01/2026,Tea,$5\n"), currency = "EGP").find().currency).isEqualTo("USD")
        assertThat(finder(tableOf("Date,Text,Amount\n15/01/2026,Tea,5\n"), currency = "EGP").find().currency).isEqualTo("EGP")
        assertThat(lines("Date,Text,Amount,Currency\n15/01/2026,Tea,-5,EUR\n16/01/2026,Dates,-3,د.إ\n17/01/2026,Coin,-1,XYZ\n18/01/2026,Odd,-1,shells\n"))
            .containsExactly("2026-01-15 EXPENSE 5 EUR | Tea", "2026-01-16 EXPENSE 3 AED | Dates", "2026-01-17 EXPENSE 1 XYZ | Coin").inOrder()
    }

    @Test
    fun `dates and amounts that could mean two things have to be confirmed`() {
        val table = tableOf("Date,Text,Amount\n03/04/2026,Tea,\"1,500\"\n04/04/2026,Tea,\"2,000\"\n")
        val reading = ReadingFinder(table, "USD", ImportSamples.NOW, locale = Locale.US).find()
        assertThat(reading.isSure).isFalse()
        assertThat(reading.isDateOrderSure).isFalse()
        assertThat(reading.unclearAmount).isEqualTo("1,500")
        assertThat(reading.decimalSign).isEqualTo('.')
        // Dinars have three decimals
        assertThat(ReadingFinder(table, "KWD", ImportSamples.NOW, locale = Locale.US).find().decimalSign).isEqualTo(',')
    }

    @Test
    fun `what the user said stays when another column changes`() {
        val table = tableOf("Date,Text,Amount,More\n03/04/2026,Tea,\"1,500\",x\n04/04/2026,Tea,\"2,000\",y\n")
        val finder = finder(table)
        val answered = finder.find().copy(dateOrder = DateOrder.MONTH_FIRST, decimalSign = ',', currency = "GBP", plainIsExpense = false)
        val changed = finder.withColumns(answered, answered.columns + (ImportField.CATEGORY to 3))
        assertThat(changed).isEqualTo(answered.copy(columns = answered.columns + (ImportField.CATEGORY to 3)))
        val otherAmount = finder.withColumns(answered, answered.columns + (ImportField.AMOUNT to 3))
        assertThat(otherAmount.dateOrder).isEqualTo(DateOrder.MONTH_FIRST)
        assertThat(otherAmount.decimalSign).isEqualTo('.')
    }

    @Test
    fun `without dates or amounts the user has to choose`() {
        val finder = finder(tableOf("Name,Colour,Size\nApple,red,small\nPear,green,small\n"))
        val reading = finder.find()
        assertThat(reading.isComplete).isFalse()
        assertThat(finder.columnNames(reading)).hasSize(3)
    }
}
