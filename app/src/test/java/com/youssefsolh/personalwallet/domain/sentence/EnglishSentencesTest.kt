package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import org.junit.After
import org.junit.Test

class EnglishSentencesTest {

    private val context = SentenceCheck.context(
        NamedWallet("cash", "Cash", "USD"), NamedWallet("visa", "Visa Gold", "USD"), NamedWallet("bank", "Bank of Cairo", "EGP"), NamedWallet("card", "Card", "USD"),
        categories = SentenceCheck.expenses(
            "food" to "Food & dining", "groceries" to "Groceries", "transport" to "Transportation", "coffee" to "Coffee & snacks",
            "rent" to "Rent/mortgage", "restaurants" to "Restaurants & bars", "pets" to "Pets", "books" to "Books & media", "travel" to "Travel"
        ) + SentenceCheck.income("income_salary" to "Salary", "income_gift" to "Gift", "income_other" to "Other income"),
        currencies = listOf(NamedCurrency("USD", "$"), NamedCurrency("EGP", "E£"))
    )
    private val check = SentenceCheck("en", context)

    @After
    fun showProblems() = check.done()

    @Test
    fun `a whole sentence fills in every field`() {
        check.expect("coffee 3.50 yesterday cash", "3.50", "coffee", daysAgo = 1, wallet = "cash", category = "coffee")
        check.expect("I paid 20 dollars for lunch today with my Visa Gold", "20.00", "lunch", 0, "visa", "USD", EXPENSE)
        check.expect("groceries milk and eggs 12.40 #home", "12.40", "milk and eggs", category = "groceries", tags = listOf("home"))
        check.expect("groceries 12", "12.00", "groceries", category = "groceries")
        check.expect("3.50", "3.50")
        check.expect("", null)
        check.expect("dinner with Anna 40 from Bank of Cairo last friday", "40.00", "dinner with Anna", 5, "bank")
        check.expect("bus 42 3.50", "3.50", "bus 42")
        check.expect("2 coffees 7", "7.00", "2 coffees", category = null)
        check.expect("taxi, 15, debit card", "15.00", "taxi", wallet = "card")
    }

    @Test
    fun `one amount is taken, and none when it is not clear`() = check.amounts(
        "coffee 5" to "5.00", "bus 42 3" to "3.00", "7 for 2 coffees" to "7.00", "coffee $4" to "4.00", "coffee 4$" to "4.00", "coffee 5usd" to "5.00",
        "2 pizzas and 3 cokes $25" to "25.00", "size 42 shoes 60" to "60.00", "iphone 15 case 20" to "20.00", "iphone 15" to null,
        "1,200 rent" to "1200.00", "rent 1,250.75" to "1250.75", "coffee 3,50" to "3.50", "2 coffees" to null, "2 kg of rice 8" to "8.00",
        "2kg apples" to null, "coffee 3.50 and cake 4.20" to null, "20 plus tip" to null, "10 or 12 for lunch" to null, "lunch 20 + 5" to null,
        "50 cents gum" to "0.50", "3 dollars 50 coffee" to null, "coffee 3 dollars 50" to "3.50", "coffee 3 dollars and 50 cents" to "3.50",
        "gum 99c" to "0.99", "parking at 8:30 5" to "5.00", "7up 2" to "2.00", "20% off shoes 45" to "45.00", "lunch at 12 15" to null,
        "dinner at 8pm 30" to "30.00", "bus 20" to "20.00", "season 3 of the show 12" to "12.00", "total 42.10 pizza 20 drinks 22.10" to "42.10",
        "coffee 0" to null, "tax 0105" to null, "coffee" to null, "3 nights hotel 240" to "240.00", "hotel 240 for 3 nights" to "240.00",
        "lunch 12.345" to "12345.00", "coffee 3.5" to "3.50", "phone +201001234567" to null, "2k laptop" to "2000.00", "laptop 1.2k" to "1200.00",
        "shoes was 80 now 60" to "60.00", "24/7 store 9" to "9.00", "sandwich 6.75 at seven eleven" to "6.75", "bus 42" to "42.00",
        "shoes 60 instead of 80" to "60.00", "flight BA 245 350" to "350.00", "flight 245 350" to "350.00", "ticket 245 350" to null, "gum .99" to "0.99", "coffee 3 .50" to "3.50",
        "dinner 20 and tip" to null, "dinner 20 and 3 tip" to null, "tip 3" to "3.00", "train at 8.30 12" to null, "2 coffees at 3.50" to "3.50", "order 50" to "50.00", "between 10 and 12 for lunch" to null, "lunch 10 to 12" to null, "beer 3.50 x 2" to "3.50", "beer 3.50x2" to "3.50", "beer 2 x 3.50" to "3.50", "beer 3 x 2" to null,
        "beer x2 7" to "7.00", "laptop 1 200" to "1200.00", "laptop 1 200.50 yesterday" to "1200.50", "dinner at 8 120" to "120.00", "coffee 5 day before yesterday" to "5.00",
        "coffee 5 EGP" to "5.00", "E£50 taxi" to "50.00", "coffee ٣٫٥٠" to "3.50", "for 2 people 30" to "30.00", "5 bucks for parking" to "5.00",
        "two beers 11" to "11.00", "20 lunch" to "20.00", "20 lunch yesterday" to "20.00", "50 groceries cash" to "50.00", "gas 40 dollars 10 gallons" to "40.00"
    )

    @Test
    fun `numbers are understood as words`() = check.amounts(
        "coffee three fifty" to "3.50", "lunch twenty dollars" to "20.00", "rent three hundred and fifty" to "350.00", "coffee five" to "5.00",
        "lunch twelve ninety nine" to "12.99", "laptop one thousand two hundred" to "1200.00", "car two and a half thousand" to "2500.00",
        "three point five dollars coffee" to "3.50", "one coffee four" to "4.00", "a hundred for shoes" to "100.00", "forty five for gas" to "45.00",
        "two thousand twenty six dollars" to "2026.00", "one beer" to null, "seven eleven snacks 6" to "6.00", "one hundred thousand" to "100000.00",
        "fifteen hundred rent" to "1500.00", "three dollars fifty coffee" to null, "coffee three dollars fifty" to "3.50", "twenty five fifty dinner" to "25.50",
        "shoes 2 thousand" to "2000.00", "2 thousand 500 rent" to "2500.00", "two coffees seven dollars" to "7.00"
    )

    @Test
    fun `days are in the past`() = check.days(
        "coffee 5 today" to 0, "coffee 5 yesterday" to 1, "coffee 5 the day before yesterday" to 2, "coffee 5 last night" to 1, "coffee 5" to null,
        "coffee 5 on monday" to 2, "coffee 5 last tuesday" to 1, "coffee 5 wednesday" to 7, "thursday lunch 12" to 6, "coffee 5 on sun" to 3,
        "sun cream 9" to null, "coffee 5 on the 5th" to 11, "coffee 5 on the 28th" to 18, "coffee 5 on the 31st" to 46, "coffee 5 december 5" to null,
        "coffee 12.50 december 5" to 11, "lunch 5th of december 9.50" to 11, "lunch 20.12.2026 9" to -4, "lunch 25/12 9" to 356, "rent dec 1st 900" to 15,
        "coffee 5 3 days ago" to 3, "coffee 5 a week ago" to 7, "coffee 5 two weeks ago" to 14, "coffee 5 tomorrow" to null, "5th avenue coffee 4" to null,
        "coffee 5 2026-12-05" to 11, "coffee 5 on 5/12" to null, "coffee 9.50 on the fifth" to 11, "coffee 5 december 25 2026" to -9, "march 3 snack 4" to 288,
        "coffee 5 yesterday morning" to 1, "friday the 4th drinks 30" to 12
    )

    @Test
    fun `amounts beside a day`() = check.amounts(
        "coffee 5 december 5" to null, "coffee 12.50 december 5" to "12.50", "lunch 20.12.2026 9" to "9.00", "lunch 9 on the 5th" to "9.00",
        "rent dec 1st 900" to "900.00", "rent december 900" to "900.00", "coffee 5 3 days ago" to "5.00", "lunch 25/12 9" to "9.00", "march 3 snack 4" to "4.00"
    )

    @Test
    fun `income only when it is said`() = check.types(
        "salary 3000" to INCOME, "got 50 from grandma" to INCOME, "got coffee 4" to null, "received 200" to INCOME, "+50 tips" to INCOME, "+ 50" to INCOME,
        "refund 20 from the store" to INCOME, "gift 20" to null, "paid salary 200 to the cleaner" to null, "got paid 900" to INCOME, "coffee 5" to null,
        "bought a bike 200" to null, "sold my bike 200" to INCOME
    )

    @Test
    fun `what the form cannot do is said`() = check.others(
        "transferred 50 to savings" to OtherKind.TRANSFER, "lent Omar 50" to OtherKind.DEBT, "Omar owes me 20" to OtherKind.DEBT, "transfer fee 3" to null,
        "100 from Cash to Visa Gold" to OtherKind.TRANSFER, "coffee 5 cash" to null,
        "sent 50 to Visa Gold" to OtherKind.TRANSFER, "paid Omar back 20" to OtherKind.DEBT, "paid my brother Omar back 20" to OtherKind.DEBT, "paid 20 for a back massage" to null
    )

    @Test
    fun `descriptions keep the words nobody understood`() {
        check.expect("bought a book for school 15", "15.00", "a book for school", type = EXPENSE, category = "books")
        check.expect("spent 30 on gas", "30.00", "gas", type = EXPENSE)
        check.expect("dog food for Rex 30 #pets #rex", "30.00", "dog food for Rex", category = "food", tags = listOf("pets", "rex"))
        check.expect("lunch 5 pounds", "5.00", "lunch", currency = "EGP")
        check.expect("lunch 5 euros", "5.00", "lunch", currency = "EUR")
        check.expect("lunch 5 Canadian dollars", "5.00", "lunch", currency = "CAD")
        check.expect("lunch 5 egyptian pounds", "5.00", "lunch", currency = "EGP")
        check.expect("salary 3000", "3000.00", "salary", type = INCOME, category = "income_salary")
        check.expect("lunch at Joe's, 12", "12.00", "lunch at Joe's")
        check.expect("birthday card for mum 4", "4.00", "birthday card for mum")
        check.expect("order #5 12.50", "12.50", "order #5")
    }

    @Test
    fun `very long and strange texts do no harm`() {
        assertThat(check.read("9".repeat(5_000)).amount).isNull()
        assertThat(check.read("🍕🍕 9.50").description).isEqualTo("🍕🍕")
        assertThat(check.read("### 5 ,,, ---").amount).isNotNull()
        check.read("three ".repeat(1_000))
        check.read("- / : . , ' \" \\ \u0000 \uD83C")
    }
}
