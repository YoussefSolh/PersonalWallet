package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.lines
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.read
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.table
import org.junit.Test

/** One made-up file for each known app, read without any help. */
class KnownFormatsTest {

    private fun appOf(name: String): SourceApp? = ImportSamples.finder(table(name)).find().also {
        assertThat(it.isSure).isTrue()
    }.app

    private fun problems(content: FileContent) = content.unreadable.map { it.line to it.problem }

    @Test
    fun `Money Lover, older layout`() {
        val content = read("money_lover.csv")
        assertThat(appOf("money_lover.csv")).isEqualTo(SourceApp.MONEY_LOVER)
        assertThat(lines(content)).containsExactly(
            "2026-02-28 EXPENSE 12.40 EUR Cash | Food & Beverage | Bread and milk",
            "2026-02-27 INCOME 2400 EUR Bank | Salary",
            "2026-02-25 TRANSFER 150 EUR Bank -> Cash",
            "2026-02-24 BALANCE_DOWN 3.10 EUR Cash",
            "2026-02-03 EXPENSE 2.75 EUR Cash | Transportation | Night bus"
        ).inOrder()
        assertThat(content.unreadableCount).isEqualTo(0)
    }

    @Test
    fun `Money Lover, newer layout, with the halves of a transfer a day apart and one that stands alone`() {
        assertThat(appOf("money_lover_2.csv")).isEqualTo(SourceApp.MONEY_LOVER)
        assertThat(lines(read("money_lover_2.csv"))).containsExactly(
            "2026-09-12 EXPENSE 240.00 SAR City Bank | Shopping > Clothing | Rain jacket",
            "2026-09-09 TRANSFER 300.00 SAR City Bank -> Pocket",
            "2026-09-01 TRANSFER 15 SAR City Bank -> Pocket",
            "2026-08-25 BALANCE_UP 50 SAR Pocket",
            "2026-06-18 BALANCE_DOWN 40 SAR Pocket",
            "2026-06-15 INCOME 5000 SAR City Bank | Salary | June salary"
        ).inOrder()
    }

    @Test
    fun `Monefy names the other wallet in the category`() {
        assertThat(appOf("monefy.csv")).isEqualTo(SourceApp.MONEFY)
        assertThat(lines(read("monefy.csv"))).containsExactly(
            "2026-09-01 BALANCE_UP 1000.00 RUB Card",
            "2026-09-02 TRANSFER 5000.00 RUB Cash -> Card",
            "2026-09-14 EXPENSE 350.50 RUB Card | Food | Bakery",
            "2026-09-15 EXPENSE 12 EUR Travel | Taxi | To the airport, early",
            "2026-09-16 INCOME 80000.00 RUB Card | Salary"
        ).inOrder()
    }

    @Test
    fun `Bluecoins starts accounts with a row and strikes others out`() {
        val content = read("bluecoins.csv")
        assertThat(appOf("bluecoins.csv")).isEqualTo(SourceApp.BLUECOINS)
        assertThat(lines(content)).containsExactly(
            "2026-07-01 08:00 BALANCE_UP 200.00 PKR Pocket | Pocket money",
            "2026-08-03 20:51 EXPENSE 550.00 PKR Pocket | Food > Eating out | Noodles",
            "2026-08-04 09:00 INCOME 3500.00 PKR Bank | Income > Work | Tutoring – Evening class",
            "2026-08-05 10:15 TRANSFER 1000.00 PKR Bank -> Pocket | Withdrawal"
        ).inOrder()
        assertThat(problems(content)).containsExactly(7 to RowProblem.CANCELLED)
    }

    @Test
    fun `the template of Bluecoins, where expenses have no minus`() {
        assertThat(appOf("bluecoins_template.csv")).isEqualTo(SourceApp.BLUECOINS)
        assertThat(lines(read("bluecoins_template.csv"))).containsExactly(
            "2026-07-09 EXPENSE 63.64 USD Checking | Household > Power | Electricity",
            "2026-07-08 08:15 INCOME 41.46 USD Checking | Others > Refunds | Refund",
            "2026-07-12 23:59 TRANSFER 100.00 USD Checking -> Savings | Reserve",
            "2026-07-25 EXPENSE 16.00 USD Checking | Food > Groceries | Groceries"
        ).inOrder()
    }

    @Test
    fun `Money Manager writes large numbers with an exponent and transfers in one row`() {
        assertThat(appOf("money_manager.tsv")).isEqualTo(SourceApp.MONEY_MANAGER)
        assertThat(lines(read("money_manager.tsv"))).containsExactly(
            "2026-03-21 23:58 EXPENSE 120.0 INR Cash | 🍜 Food > Lunch | Dosa",
            "2026-03-20 08:00 INCOME 26117089 INR Bank | Salary | March – paid early",
            "2026-03-19 18:30 TRANSFER 2000.0 INR Bank -> Cash",
            "2026-03-02 10:00 BALANCE_DOWN 55.0 INR Cash"
        ).inOrder()
    }

    @Test
    fun `Money Manager in another main currency, with the amount in the currency of the account`() {
        assertThat(appOf("money_manager_2.csv")).isEqualTo(SourceApp.MONEY_MANAGER)
        assertThat(lines(read("money_manager_2.csv"))).containsExactly(
            "2026-12-06 07:10 EXPENSE 45000 VND Wallet | Food | Pho",
            "2026-12-05 21:00 EXPENSE 100.0 USD Travel | Taxi",
            "2026-11-30 09:00 TRANSFER 500000 VND Bank -> Wallet"
        ).inOrder()
    }

    @Test
    fun `Wallet by BudgetBakers with decimal commas`() {
        assertThat(appOf("budgetbakers.csv")).isEqualTo(SourceApp.BUDGETBAKERS)
        assertThat(lines(read("budgetbakers.csv"))).containsExactly(
            "2026-01-15 14:30 EXPENSE 250.00 CZK Checking | Groceries | Corner shop – Milk, eggs",
            "2026-01-10 09:00 INCOME 31000.00 CZK Checking | Wage, invoices | January",
            "2026-01-12 18:20 TRANSFER 1000.00 CZK Checking -> Savings"
        ).inOrder()
    }

    @Test
    fun `Spendee between two currencies, and with a wallet that was not exported`() {
        assertThat(appOf("spendee.csv")).isEqualTo(SourceApp.SPENDEE)
        // The file has the time of a place an hour ahead
        assertThat(lines(read("spendee.csv"))).containsExactly(
            "2026-01-15 13:30 EXPENSE 8.4 EUR Everyday | Food & Drink | Pizza",
            "2026-01-16 08:00 INCOME 1800 EUR Everyday | Salary",
            "2026-01-17 09:00 TRANSFER 50 EUR Everyday -> Trip 54.5 USD",
            "2026-01-20 09:00 BALANCE_DOWN 20 EUR Everyday"
        ).inOrder()
    }

    @Test
    fun `1Money lists the balances of the accounts below the transactions`() {
        val content = read("one_money.csv")
        assertThat(appOf("one_money.csv")).isEqualTo(SourceApp.ONE_MONEY)
        assertThat(lines(content)).containsExactly(
            "2026-12-29 EXPENSE 3.72 PLN Card | Transport > Bus",
            "2026-12-29 EXPENSE 100 PLN Card | Leisure | Pool",
            "2026-12-28 TRANSFER 72.51 PLN Envelope -> Card",
            "2026-12-26 TRANSFER 43 PLN Card -> Travel 10 EUR",
            "2026-12-25 INCOME 600 PLN Card | Gifts | From grandma"
        ).inOrder()
        assertThat(problems(content)).containsExactly(7 to RowProblem.SAME_WALLET)
        assertThat(content.balances.mapKeys { it.key.name }.mapValues { it.value.toPlainString() })
            .containsExactly("Card", "1204.30", "Envelope", "27.49", "Travel", "10")
    }

    @Test
    fun `1Money in another language`() {
        assertThat(appOf("one_money_ru.csv")).isEqualTo(SourceApp.ONE_MONEY)
        assertThat(lines(read("one_money_ru.csv"))).containsExactly(
            "2026-03-15 EXPENSE 12.5 EUR Кошелёк | Продукты | Хлеб",
            "2026-03-14 INCOME 1000 EUR Кошелёк | Зарплата",
            "2026-03-13 TRANSFER 50 EUR Кошелёк -> Копилка"
        ).inOrder()
    }

    @Test
    fun `Cashew books a transfer as two corrections of a balance`() {
        assertThat(appOf("cashew.csv")).isEqualTo(SourceApp.CASHEW)
        assertThat(lines(read("cashew.csv"))).containsExactly(
            "2026-01-15 13:45 EXPENSE 12.5 USD Bank | Food > Groceries | Groceries – Weekly",
            "2026-01-31 09:00 INCOME 2000.0 USD Bank | Income | Paycheck",
            "2026-02-01 10:14 TRANSFER 60.0 USD Bank -> Cash",
            "2026-02-03 10:00 BALANCE_UP 1.3 USD Cash"
        ).inOrder()
    }

    @Test
    fun `Ivy Wallet in UTF-16, with a payment that is only planned`() {
        val content = read("ivy_wallet.csv")
        assertThat(appOf("ivy_wallet.csv")).isEqualTo(SourceApp.IVY_WALLET)
        assertThat(lines(content)).containsExactly(
            "2026-03-01 10:00 EXPENSE 1012.50 USD Cash | Food | Lunch, \"big\" – with friends",
            "2026-03-02 23:30 INCOME 0.02 EUR Bank | Car",
            "2026-03-03 10:00 TRANSFER 100.00 USD Cash -> Bank 92.40 EUR",
            "2026-03-04 10:00 BALANCE_DOWN 3.00 USD Cash"
        ).inOrder()
        assertThat(problems(content)).containsExactly(6 to RowProblem.PLANNED)
    }

    @Test
    fun `My Expenses with a split transaction, a void one and both sides of a transfer`() {
        val content = read("my_expenses.csv")
        assertThat(appOf("my_expenses.csv")).isEqualTo(SourceApp.MY_EXPENSES)
        assertThat(lines(content)).containsExactly(
            "2026-12-15 EXPENSE 20.00 USD Giro | Hobbies | Bookshop",
            "2026-12-16 INCOME 30.00 USD Giro | Work > Side job | Note with \"quotes\"",
            "2026-12-17 TRANSFER 60.00 USD Giro -> Purse",
            "2026-12-18 EXPENSE 40.00 USD Giro | Food > Fruit | Market",
            "2026-12-18 EXPENSE 30.00 USD Giro | Household | Market"
        ).inOrder()
        assertThat(problems(content)).containsExactly(8 to RowProblem.CANCELLED)
    }

    @Test
    fun `My Expenses in French, one account without its name`() {
        assertThat(appOf("my_expenses_fr.csv")).isEqualTo(SourceApp.MY_EXPENSES)
        assertThat(lines(read("my_expenses_fr.csv"))).containsExactly(
            "2026-12-15 EXPENSE 4.20 USD | Alimentation | Boulangerie",
            "2026-12-16 TRANSFER 50.00 USD Livret ->"
        ).inOrder()
    }

    @Test
    fun `an export of this app`() {
        assertThat(appOf("this_app.csv")).isEqualTo(SourceApp.THIS_APP)
        assertThat(lines(read("this_app.csv"))).containsExactly(
            "2026-03-15 10:30 EXPENSE 50.00 USD Everyday | Food & Dining | =1+1 for lunch",
            "2026-03-14 09:00 INCOME 1200.50 USD Everyday | Salary",
            "2026-03-13 09:00 BALANCE_DOWN 100.00 USD Everyday | To the piggy bank",
            "2026-03-12 09:00 EXPENSE 20.00 USD Everyday",
            "2026-03-11 09:00 BALANCE_DOWN 60.00 USD Everyday | Sam"
        ).inOrder()
    }

    private fun tagsIn(text: String): List<List<String>> = read(CsvTable.read(text)).entries.map { it.tags }

    @Test
    fun `labels, tags and events of other apps`() {
        assertThat(read("money_lover.csv").entries.map { it.tags }).containsExactly(
            emptyList<String>(), emptyList<String>(), emptyList<String>(), emptyList<String>(), listOf("Trip")
        ).inOrder()
        assertThat(read("spendee.csv").entries.first().tags).containsExactly("friends", "weekend").inOrder()
        // Bluecoins has a space between two labels
        assertThat(
            tagsIn("Type,Date,Set Time,Name,Amount,Currency,Category Group,Category,Account,Notes,Labels,Status\n" +
                "Expense,2026-08-03 20:51:39.478,20:51,Noodles,-5.00,USD,Food,Out,Pocket,,trip Rome,\n")
        ).containsExactly(listOf("trip", "Rome"))
        assertThat(
            tagsIn("Date,Account,Category,Subcategory,Note,USD,Income/Expense,Tag,Description,Amount,Currency,Account\n" +
                "12/06/2026 07:10:00,Wallet,Food,,Pho,4,Expense,Trip,,4,USD,4\n")
        ).containsExactly(listOf("Trip"))
        assertThat(
            tagsIn("account;category;currency;amount;ref_currency_amount;type;note;date;transfer;payee;labels\n" +
                "Checking;Groceries;CZK;-250;-250;Expenses;Milk;2026-01-15 14:30:45;false;;Trip|Rome\n")
        ).containsExactly(listOf("Trip", "Rome"))
        assertThat(
            tagsIn("DATE,TYPE,FROM ACCOUNT,TO ACCOUNT / TO CATEGORY,AMOUNT,CURRENCY,AMOUNT 2,CURRENCY 2,TAGS,NOTES\n" +
                "12/29/26,Expense,Card,Leisure,3.72,PLN,3.72,PLN,\"Trip, Rome\",Pool\n")
        ).containsExactly(listOf("Trip", "Rome"))
        // My Expenses quotes a tag with a comma in it
        assertThat(
            tagsIn("Account;Split transaction;Date;Counterparty;Income;Expense;Category;Notes;Payment method;Status;Tags\n" +
                "Giro;;15/12/2026;Bookshop;0;20.00;Hobbies;;;;Trip, 'Rome, Italy'\n")
        ).containsExactly(listOf("Trip", "Rome Italy"))
    }

    @Test
    fun `both halves of a transfer bring their tags`() {
        assertThat(
            tagsIn("Date,Wallet,Type,Category name,Amount,Currency,Note,Labels,Author\n" +
                "2026-01-17T10:00:00+01:00,Everyday,Outgoing Transfer,Transfer,-50,EUR,,trip,Me\n" +
                "2026-01-17T10:00:00+01:00,Savings,Incoming Transfer,Transfer,50,EUR,,\"Trip,aside\",Me\n")
        ).containsExactly(listOf("trip", "aside"))
    }

    @Test
    fun `a file nobody knows can have tags, and a German day is none`() {
        assertThat(tagsIn("Date,Description,Amount,Tags\n2026-01-15,Tea,-3,\"#trip, fun\"\n2026-01-16,Tea,-3,\n"))
            .containsExactly(listOf("trip", "fun"), emptyList<String>()).inOrder()
        assertThat(tagsIn("Tag,Text,Betrag\n15.01.2026,Tee,-3\n16.01.2026,Tee,-4\n").flatten()).isEmpty()
    }
}
