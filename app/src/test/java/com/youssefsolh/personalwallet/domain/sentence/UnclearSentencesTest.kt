package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import java.util.Random
import org.junit.Test

/** Sentences that are easily understood wrongly. A field that stays empty costs a moment, a wrong one is saved. */
class UnclearSentencesTest {

    private val categories = SentenceCheck.expenses("food" to "Food & dining", "groceries" to "Groceries", "gifts" to "Gifts") +
        SentenceCheck.income("income_salary" to "Salary", "income_gift" to "Gift", "income_rental" to "Rental income")
    private val usd = NamedCurrency("USD", "$")

    private fun context(vararg currencies: NamedCurrency = arrayOf(usd), wallets: List<NamedWallet> = listOf(NamedWallet("cash", "Cash", currencies[0].code))) =
        SentenceCheck.context(*wallets.toTypedArray(), categories = categories, currencies = currencies.toList())

    private fun check(language: String, context: SentenceContext = context(), test: SentenceCheck.() -> Unit) = SentenceCheck(language, context).apply(test).done()

    @Test
    fun `of two bare numbers neither is taken`() = check("en") {
        amounts(
            "shoes 80 discount 20" to null, "groceries 50 gave 100" to null, "coffee 4 paid with 10" to null, "taxi 17 change 3" to null, "taxi 17, gave 20 got 3 back" to null,
            "beer 5 at pier 39" to null, "80 for levis 501" to null, "coffee 3 cake 4" to null, "milk 2 bread 3 eggs 4" to null, "gas 40 on 5" to null, "20 lunch 5 coffee" to null,
            "dinner 60 at studio 54" to null, "coffee 3.50 and cake 4" to null, "shirts 3 at 10" to null, "3 for 10" to null, "taxi 17 change 3.50" to null, "train 40 coffee 5" to null, "car 5 k" to null
        )
    }

    @Test
    fun `where the words say what the other number is, the amount is clear`() = check("en") {
        amounts(
            "dinner 45 for 4" to "45.00", "dinner 45 for two" to "45.00", "lunch 25 for 2 yesterday" to "25.00", "2 shirts 40" to "40.00", "bus 42 3" to "3.00", "size 42 shoes 60" to "60.00",
            "apartment 12 repair 300" to "300.00", "parking 6 level 3" to "6.00", "2 coffees 7" to "7.00", "dinner at 8 120" to "120.00", "12 roses 35" to "35.00", "coffee 3 dollars for 2" to "3.00", "coffee 3.50 at 8" to "3.50"
        )
    }

    @Test
    fun `people who share a price are not the price, in every language`() {
        val sentences = mapOf(
            "ar" to "عشا 45 ل 4", "es" to "cena 45 para 4", "fr" to "dîner 45 pour 4", "pt" to "jantar 45 para 4", "ru" to "ужин 45 на 4", "id" to "makan 45 untuk 4",
            "hi" to "खाना 45 4 लोग", "bn" to "খাবার 45 4 জন", "zh" to "晚饭45，4人"
        )
        for ((language, sentence) in sentences) check(language) { amounts(sentence to "45.00") }
    }

    @Test
    fun `of two bare numbers neither is taken, in every language`() {
        val sentences = mapOf(
            "ar" to "قهوة 3 كيك 4", "es" to "café 3 tarta 4", "fr" to "café 3 gâteau 4", "pt" to "café 3 bolo 4", "ru" to "кофе 3 торт 4", "id" to "kopi 3 kue 4",
            "hi" to "कॉफी 3 केक 4", "bn" to "কফি 3 কেক 4", "zh" to "咖啡3蛋糕4"
        )
        for ((language, sentence) in sentences) check(language) { amounts(sentence to null) }
    }

    @Test
    fun `a currency the user has not added is still one`() = check("en") {
        for ((text, code) in listOf("lunch 20 chf" to "CHF", "lunch 20 CHF" to "CHF", "lunch AED 50" to "AED", "hotel ฿2000" to "THB", "taxi 300 baht" to "THB", "dinner 200 zloty" to "PLN", "lunch 5000 LBP" to "LBP")) {
            assertThat(read(text).currency).isEqualTo(code)
        }
        amounts("lunch 500000 lbp" to "500000")
    }

    @Test
    fun `codes and symbols that are words too`() {
        check("en", context(NamedCurrency("HNL", "L"), usd)) { amounts("2 l milk 35" to "35.00", "2l milk 35" to "35.00", "2 l milk 3.50" to "3.50", "L35 milk" to "35.00") }
        check("en", context(NamedCurrency("HTG", "G"), usd)) { amounts("200 g ham 35" to "35.00", "200g ham 35" to "35.00") }
        check("en", context(NamedCurrency("CUP", "CUP$"), usd)) { amounts("1 cup coffee 3" to "3.00", "coffee 3 CUP" to "3.00") }
        check("en", context(NamedCurrency("ALL", "Lek"), usd)) {
            assertThat(read("coffee for all 12").currency).isNull()
            assertThat(read("coffee 12 ALL").currency).isEqualTo("ALL")
        }
        check("en", context(NamedCurrency("TRY", "₺"), usd)) { assertThat(read("try 5 lunch").currency).isNull() }
        check("en") { assertThat(read("top 40 mad 5").currency).isNull() }
    }

    @Test
    fun `a wallet with the name of a currency leaves the amount its currency`() =
        check("en", context(usd, NamedCurrency("LBP", "LL", 0), wallets = listOf(NamedWallet("pounds", "Pounds", "LBP"), NamedWallet("dollars", "Dollars", "USD")))) {
            amounts("coffee 3 dollars 50" to "3.50", "coffee 3.50 dollars" to "3.50")
            assertThat(read("coffee 3.50 from dollars").walletId).isEqualTo("dollars")
        }

    @Test
    fun `there are no cents where the currency has none`() = check("en", context(NamedCurrency("LBP", "LL", 0), usd)) {
        amounts("gum 50 cents" to null, "gum 50c" to null, "coffee 350000" to "350000")
    }

    @Test
    fun `a day to come is not a day in the past`() {
        val sentences = mapOf(
            "en" to listOf("lunch 12 next friday", "tea 5 tomorrow"), "ar" to listOf("قهوة 5 بكرة", "قهوة 5 الجمعة الجاية"), "es" to listOf("cena 20 mañana", "cena 20 el próximo viernes"),
            "fr" to listOf("dîner 20 demain", "dîner 20 vendredi prochain"), "pt" to listOf("jantar 20 amanhã", "jantar 20 na próxima sexta"), "ru" to listOf("ужин 20 завтра", "ужин 20 в следующую пятницу"),
            "id" to listOf("makan 20 besok", "makan 20 jumat depan"), "hi" to listOf("खाना 20 अगले शुक्रवार"), "bn" to listOf("খাবার 20 আগামীকাল", "খাবার 20 আগামী শুক্রবার"), "zh" to listOf("晚饭20明天", "下周五晚饭20")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertThat(sentence to read.day).isEqualTo(sentence to null)
            assertThat(sentence to read.isInFuture).isEqualTo(sentence to true)
        }
        assertThat(SentenceReader().read("tea 5 yesterday", "en", context()).isInFuture).isFalse()
        // "Mañana" is the morning as well
        assertThat(SentenceReader().read("café 5 esta mañana", "es", context()).isInFuture).isFalse()
    }

    @Test
    fun `wages that the user pays are no income`() {
        val paid = mapOf(
            "en" to listOf("maid salary 200", "babysitter wages 80", "bonus for the driver 50", "received parcel 5"), "ar" to listOf("راتب الشغالة 200"), "es" to listOf("sueldo de la asistenta 200"),
            "fr" to listOf("salaire nounou 200"), "pt" to listOf("salário da empregada 200"), "ru" to listOf("зарплата няне 5000"), "id" to listOf("gaji pembantu 500"), "hi" to listOf("नौकरानी का वेतन 200"),
            "bn" to listOf("কাজের লোকের বেতন 200"), "zh" to listOf("给保姆工资3000")
        )
        for ((language, list) in paid) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertThat(sentence to (read.type == INCOME)).isEqualTo(sentence to false)
            assertThat(sentence to (read.categoryId == "income_salary")).isEqualTo(sentence to false)
        }
        val received = mapOf(
            "en" to listOf("salary 3000", "my salary 3000 today", "got my salary 3000", "bonus 500", "received 50 from mom", "salary from Acme 3000", "december salary 3000"),
            "ar" to listOf("راتب 5000", "قبضت المرتب 5000", "استلمت 500"), "es" to listOf("sueldo 1500", "cobré el sueldo 1500", "recibí 50 de mamá"), "fr" to listOf("salaire 1500", "j'ai reçu 50"),
            "pt" to listOf("salário 1500", "recebi 50"), "ru" to listOf("зарплата 50000", "получил зарплату 50000"), "id" to listOf("gaji 5000", "terima 50"), "hi" to listOf("वेतन 5000", "500 मिले"),
            "bn" to listOf("বেতন 5000", "500 পেয়েছি"), "zh" to listOf("工资8000", "发工资8000")
        )
        for ((language, list) in received) for (sentence in list) {
            assertThat(sentence to SentenceReader().read(sentence, language, context()).type).isEqualTo(sentence to INCOME)
        }
    }

    /** Words of the language, numbers and signs in any order, always the same ones. */
    @Test
    fun `no text makes the reader stumble`() {
        val random = Random(7)
        val signs = listOf("5", "12", "3.50", "1,200", "0", "00", "999999999", "2026", ".5", ",9", "1 000", "$", "€", "#", "-", "/", ":", "x", "%", "+", "(", "٣", "५", "'", "½", "😀", "\uD83D", "\u200F", "\u0301")
        for (language in SentenceWords.offered) {
            val words = SentenceWords.of(language)!!
            val lists = with(words) {
                listOf(numbers, numberJoins, fractionsAfter, fractionsBefore, dayWords, afterAgo, beforeAgo, dayNumbers, smallCoins, pointWords, countedThings, sharedBy, settling, tomorrow, more, or, times, wages, received) +
                    months + weekdays + currencies.values
            }
            val pool = lists.flatMap { it.split(',') }.map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() } + signs
            repeat(1_500) {
                val text = List(1 + random.nextInt(12)) { pool[random.nextInt(pool.size)] }.joinToString(if (random.nextInt(3) == 0) "" else " ")
                val read = runCatching { SentenceReader().read(text, language, context()) }
                assertWithMessage("$language: $text").that(read.exceptionOrNull()).isNull()
                assertWithMessage("$language: $text").that(read.getOrThrow().amount?.signum() ?: 1).isEqualTo(1)
            }
        }
    }

    @Test
    fun `a category belongs to the type of the form`() {
        val income = context().copy(type = INCOME)
        val read = SentenceReader().read("groceries 20", "en", income)
        assertThat(read.type).isNull()
        assertThat(read.categoryId).isNull()
        assertThat(SentenceReader().read("gift 20", "en", income).categoryId).isEqualTo("income_gift")
        assertThat(SentenceReader().read("bought groceries 20", "en", income).run { type to categoryId }).isEqualTo(EXPENSE to "groceries")
        assertThat(SentenceReader().read("salary 20", "en", context().copy(type = EXPENSE)).run { type to categoryId }).isEqualTo(INCOME to "income_salary")
    }
}
