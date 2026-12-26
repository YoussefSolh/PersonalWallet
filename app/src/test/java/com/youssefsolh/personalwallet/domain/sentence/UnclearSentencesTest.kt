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
            "shoes 80 discount 20" to null, "shoes 80 coupon 20" to null, "shoes 50 euros coupon 20 euros" to null, "taxi 17 change 3" to null, "taxi 17, gave 20 got 3 back" to null,
            "beer 5 at pier 39" to null, "80 for levis 501" to null, "coffee 3 cake 4" to null, "milk 2 bread 3 eggs 4" to null, "gas 40 on 5" to null, "20 lunch 5 coffee" to null,
            "dinner 60 at studio 54" to null, "coffee 3.50 and cake 4" to null, "shirts 3 at 10" to null, "3 for 10" to null, "taxi 17 change 3.50" to null, "train 40 coffee 5" to null, "car 5 k" to null
        )
    }

    @Test
    fun `where the words say what the other number is, the amount is clear`() = check("en") {
        amounts(
            "dinner 45 for 4" to "45.00", "dinner 45 for two" to "45.00", "lunch 25 for 2 yesterday" to "25.00", "2 shirts 40" to "40.00", "bus 42 3" to "3.00", "size 42 shoes 60" to "60.00",
            "parking 6 level 3" to "6.00", "2 coffees 7" to "7.00", "dinner at 8 120" to "120.00", "12 roses 35" to "35.00", "coffee 3 dollars for 2" to "3.00", "coffee 3.50 at 8" to "3.50"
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
    fun `thousands with a space are one number, whatever the space`() {
        val russia = context(NamedCurrency("RUB", "₽")).copy(decimalSeparator = ',', groupingSeparator = '\u00A0')
        check("ru", russia) {
            for (space in listOf(" ", "\u00A0", "\u202F", "\u2009")) amounts(
                "аренда 35${space}000" to "35000.00", "аренда 125${space}350 рублей" to "125350.00", "за декабрь 35${space}000 рублями" to "35000.00", "ремонт около 12${space}000 руб" to "12000.00",
                "машина 1${space}250${space}000 рублей" to "1250000.00", "аренда 35${space}350,50 руб." to "35350.50", "квартира 35${space}000" to "35000.00", "в среду 12${space}500 рублей ремонт" to "12500.00"
            )
            amounts("обед в 14 500" to null, "рейс 245 350" to null, "врач в 14 500 рублей" to null, "билет 245 350" to null)
        }
        val france = context(NamedCurrency("EUR", "€")).copy(decimalSeparator = ',', groupingSeparator = '\u202F')
        check("fr", france) {
            for (space in listOf(" ", "\u00A0", "\u202F")) amounts("loyer 1${space}250" to "1250.00", "voiture 12${space}350 euros" to "12350.00", "bateau 125${space}350 euros" to "125350.00", "loyer le 5 1${space}250,50 €" to "1250.50")
        }
    }

    @Test
    fun `the price of one is not what was paid`() {
        val each = mapOf(
            "en" to "3 pens 4 each", "ar" to "اقلام 4 للواحد", "es" to "bolis 4 cada uno", "fr" to "stylos 4 chacun", "pt" to "canetas 4 cada", "ru" to "ручки 4 за штуку", "id" to "pulpen 4 per biji",
            "hi" to "पेन 4 प्रति पीस", "bn" to "কলম 4 প্রতিটা", "zh" to "笔每支4元"
        )
        for ((language, sentence) in each) check(language) { amounts(sentence to null) }
        check("en") { amounts("rice 4 per kilo" to null, "2 nights at 95" to null, "2 coffees at 3.50" to null, "3 pens 4 at the shop" to "4.00", "rice 4/kg" to null, "3 pens 4 each total 12" to "12.00", "3 pens 4 each 12" to null) }
    }

    @Test
    fun `whatever was handed over leaves the amount open`() {
        val sentences = mapOf(
            "en" to listOf("coffee 4 paid with 10", "gave 20 for 4", "paid with 50 for 3", "gave 50 for 2 shirts and 3", "gave omar 20 coffee 3", "coffee 4 gave 10 change 6", "taxi 17, gave 20 got 3 back"),
            "ar" to listOf("قهوة 4 دفعت له 10", "دفعت له 20 ل 3", "اعطيته 20 ل 4", "الباقي 5 دفعت 20"), "es" to listOf("café 4 pagué con 10", "le di 20 para 4"), "fr" to listOf("café 4 payé avec 10", "donné 20 pour 4"),
            "pt" to listOf("café 4 paguei com 10", "dei 20 para 4"), "ru" to listOf("кофе 4 дал 10"), "id" to listOf("kopi 4 kasih 10"), "hi" to listOf("चाय 4 10 का नोट दिया"), "bn" to listOf("চা 4 10 টাকার নোট দিলাম"), "zh" to listOf("咖啡4给了10")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to null) }
        check("en") { amounts("gave 20 to charity" to "20.00", "gave 20 to 2 kids" to "20.00") }
    }

    @Test
    fun `an old and a new price leave the amount open`() {
        val sentences = mapOf(
            "en" to listOf("shoes was 80 now 60", "before 80 now 60", "shoes were 80 socks 5", "taxi was 20 tip 2", "lunch was 12 coffee 5", "lunch was 12 coffee was 5"), "ar" to listOf("الغدا كان 20 والقهوة 5"),
            "es" to listOf("antes 80 ahora 60"), "fr" to listOf("avant 80 maintenant 60"), "zh" to listOf("晚饭本来80现在60")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to null) }
    }

    @Test
    fun `was before one amount says nothing`() {
        val sentences = mapOf(
            "en" to listOf("dinner was 45 for 4", "dinner was 45 for two", "the bill was 45 for 3", "dinner was 45 with 3 friends"), "ar" to listOf("العشا كان 45 ل 4", "العشا كان ب 45 لأربعة"),
            "es" to listOf("la cena era 45 para 4", "la cena fue 45 para 4", "cena eran 45 para 4"), "fr" to listOf("le dîner était 45 pour 4"), "pt" to listOf("o jantar era 45 para 4", "o jantar foi 45 para 4", "jantar estava 45 para 4")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to "45.00") }
    }

    @Test
    fun `for so many is only clear beside a much larger amount`() = check("en") {
        amounts(
            "eggs 12 for 3" to null, "donuts 6 for 5" to null, "socks 5 for 4" to null, "oranges 10 for 2" to null, "lunch 12 for 14" to null, "books 30 for 20" to null, "45 for 5 plates" to "45.00",
            "coffee 3 for 2 people" to "3.00"
        )
    }

    @Test
    fun `the number of a bus or a room is a name only right before the price`() {
        val sentences = mapOf(
            "en" to listOf("lunch 12 bus 3", "bus 3 lunch 12", "room 80 dinner 90", "house 500 food 40", "train 2 coffee 5", "exit 3 taxi 20", "class 15 lunch 20", "iphone 900 case 20", "TV 300 lamp 400", "apartment 12 repair 300", "laptop 2020 mouse 2030"),
            "es" to listOf("bus 3 comida 12"), "fr" to listOf("bus 3 repas 12"), "pt" to listOf("ônibus 3 almoço 12"), "zh" to listOf("公交3午饭12")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to null) }
        check("en") { amounts("bus 42 3" to "3.00", "bus 42 yesterday 3" to "3.00", "iphone 15 900" to "900.00", "insurance 2026 450" to "450.00", "BA 245 350" to "350.00", "size 42 shoes 60" to "60.00") }
    }

    @Test
    fun `a bare number beside a price with decimals or a currency may be a price as well`() {
        val sentences = mapOf(
            "en" to listOf("lunch 12 coffee 3.20", "coffee 4 and cake 3.50", "now 65 was 89.99", "taxi 20 \$5 coffee", "taxi 20 5 dollars coffee", "lunch 12 groceries 3.20"), "ar" to listOf("غداء 12 قهوة 3.20", "قهوة 4 وكيك 3.50"),
            "es" to listOf("almuerzo 12 café 3.20", "ahora 65 antes 89.99"), "fr" to listOf("déjeuner 12 café 3.20", "café 4 et gâteau 3.50"), "pt" to listOf("almoço 12 café 3.20", "café 4 e bolo 3.50"),
            "ru" to listOf("обед 12 кофе 3.20"), "hi" to listOf("खाना 12 कॉफ़ी 3.20"), "bn" to listOf("খাবার 12 কফি 3.20"), "zh" to listOf("午饭12咖啡3.20")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to null) }
        check("en") {
            amounts(
                "bus 14 2.50" to "2.50", "2 tickets \$26" to "26.00", "2 shirts \$26" to "26.00", "2 shirts 26.50" to "26.50", "\$26 2 shirts" to "26.00", "bus 14 \$3" to "3.00", "BA 245 89.50" to "89.50",
                "insurance 2026 450.50" to "450.50", "coffee 3.50 at 8" to "3.50", "size 42 shoes 59.90" to "59.90", "2 kg apples 3.20" to "3.20", "2 coffees at 3.50" to null, "beer 2 x 3.50" to "3.50", "dinner 45.50 for 4" to "45.50"
            )
        }
    }

    @Test
    fun `split between so many is not said for sure`() {
        for ((language, sentence) in mapOf("en" to "dinner 48 between 4", "es" to "cena 48 entre 4", "fr" to "dîner 48 entre 4", "pt" to "jantar 48 entre 4")) check(language) { amounts(sentence to null) }
    }

    @Test
    fun `the price of each one in Arabic needs no preposition`() = check("ar") {
        amounts("اقلام الواحد 4" to null, "تذاكر الواحدة 50" to null, "3 تذاكر الواحد 50" to null)
    }

    @Test
    fun `things that are usually counted are not shared`() = check("en") {
        amounts("eggs 30 for 4" to null, "bottles 24 for 6" to null, "dinner 45 for 4" to "45.00")
    }

    @Test
    fun `wages in the plural are paid rather than received`() {
        for ((language, sentence) in listOf("en" to "salaries staff 900", "en" to "salaries 900", "es" to "sueldos 900", "fr" to "salaires 900", "pt" to "salários 900", "ar" to "رواتب 900")) {
            assertThat(sentence to SentenceReader().read(sentence, language, context()).run { type to isTypeUnsure }).isEqualTo(sentence to (null to true))
        }
    }

    @Test
    fun `a small number word behind a thing may be its price`() {
        val sentences = mapOf(
            "en" to listOf(
                "eggs 4.20 milk two", "sushi 27.50 beer six", "groceries 64.50 coffee three", "lunch \$12 coffee three", "coffee three and lunch 12.50", "coffee three lunch 12", "coffee three lunch 12.50", "bread two milk 3",
                "bread two milk three", "bread two and milk three", "coffee two cake four tea one", "parking 6 tip one", "taxi 12 tip two", "beer five wine nine", "water one sandwich 6", "tea two yesterday cake 4",
                "lunch 12.50 tip two", "taxi 12.50 plus two"
            ),
            "pt" to listOf("farmácia 36.90 band-aid sete", "pão três leite 6", "pão três leite dois", "almoço 12.50 café dois"), "es" to listOf("comida 12.50 café dos", "pan dos leche 3", "pan dos leche tres"),
            "fr" to listOf("déjeuner 12.50 café deux", "pain deux lait 3", "pain deux lait trois"), "id" to listOf("makan 12.50 kopi dua", "roti lima susu 6"), "ar" to listOf("غدا 12.50 قهوة خمسة", "خبز خمسة حليب 6", "خبز خمسة حليب ستة"),
            "hi" to listOf("दवा 85.50 चाय दस", "दवा 85.50 चाय पाँच", "दवा 85.50 चाय दो", "ब्रेड पाँच दूध 60", "ब्रेड पाँच दूध सात"), "zh" to listOf("面包三牛奶8", "药12.5水两块")
        )
        for ((language, list) in sentences) check(language) { for (sentence in list) amounts(sentence to null) }
    }

    @Test
    fun `a small number word at the beginning or behind a small word counts`() {
        check("en") { amounts("two coffees 7.50" to "7.50", "lunch with two friends 38" to "38.00", "one coffee 4" to "4.00", "coffee five" to "5.00") }
        check("es") { amounts("tomé un café 2" to "2.00", "cena 20 con una amiga" to "20.00") }
        check("fr") { amounts("mangé une pizza 12" to "12.00") }
        check("pt") { amounts("comi uma pizza 12" to "12.00") }
        // "Do" is two, and "write it down"
        check("hi") { amounts("90 रुपये आइसक्रीम लिख दो" to "90.00", "चाय 20 जोड़ दो" to "20.00") }
    }

    @Test
    fun `quantities are not prices`() = check("en") {
        amounts("water 6x1.5l 4" to "4.00", "paper 3 rolls 6" to "6.00", "levis 501 80" to "80.00", "2 cola 4 chips 3" to null, "3 oranges 2" to null, "12 a head 48" to null)
    }

    @Test
    fun `the price of seven eleven is one in digits`() = check("en") {
        amounts("lunch 7.11 dollars" to "7.11", "lunch $7.11" to "7.11", "coffee 7.11" to "7.11", "seven eleven snacks 6" to "6.00")
    }

    @Test
    fun `the electricity company of Indonesia is no currency`() {
        val indonesia = context(NamedCurrency("IDR", "Rp", 0)).copy(decimalSeparator = ',', groupingSeparator = '.')
        check("id", indonesia) {
            for (sentence in listOf("bayar pln 350000", "PLN 350rb", "token pln 350 ribu", "listrik PLN 350.000")) {
                assertWithMessage(sentence).that(read(sentence).run { amount?.toInt() to currency }).isEqualTo(350_000 to null)
            }
        }
        assertThat(SentenceReader().read("makan 20 PLN", "id", context(NamedCurrency("PLN", "zł"))).currency).isEqualTo("PLN")
    }

    @Test
    fun `another country's currency does not choose the wallet`() {
        val wallets = listOf(NamedWallet("home", "Main", "EUR"), NamedWallet("dollars", "Dollars", "USD"), NamedWallet("es", "Dólares", "USD"), NamedWallet("ar", "دولار", "USD"), NamedWallet("ru", "Доллары", "USD"))
        val sentences = mapOf(
            "en" to listOf("lunch 20 canadian dollars", "lunch 20 singapore dollars"), "es" to listOf("cena 20 dólares canadienses"), "ar" to listOf("غداء 20 دولار كندي"), "ru" to listOf("обед 20 канадских долларов"),
            "id" to listOf("makan 20 dolar singapura"), "fr" to listOf("dîner 20 dollars canadiens"), "pt" to listOf("jantar 20 dólares canadenses")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context(NamedCurrency("EUR", "€"), usd, wallets = wallets))
            assertWithMessage(sentence).that(read.walletId).isNull()
            assertWithMessage(sentence).that(read.currency).isAnyOf("CAD", "SGD")
            assertWithMessage(sentence).that(read.description.split(' ')).hasSize(1)
        }
    }

    /** The names that several currencies share. Only the user's own say which, or the word for the country. */
    @Test
    fun `a name that several currencies share names none that the user has not`() {
        val sentences = mapOf(
            "en" to listOf("taxi 3000 dinars", "taxi 20 pounds", "taxi 20 pesos", "taxi 20 crowns", "taxi 20 francs", "taxi 20 rupees", "taxi $20"),
            "es" to listOf("taxi 3000 dinares", "taxi 20 pesos", "taxi 20 francos"), "fr" to listOf("taxi 3000 dinars", "taxi 20 dollars"),
            "pt" to listOf("táxi 20 pesos", "táxi 20 dólares"), "ru" to listOf("такси из аэропорта белграда 3000 динар", "такси 200 лир", "такси 20 крон", "такси 20 фунтов"),
            "ar" to listOf("تاكسي 20 دينار", "تاكسي 20 ريال"), "id" to listOf("taksi 20 dolar"), "hi" to listOf("टैक्सी 20 डॉलर"), "bn" to listOf("ট্যাক্সি 20 ডলার"), "zh" to listOf("打车20美元", "打车$20")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context(NamedCurrency("EUR", "€")).copy(wallets = listOf(NamedWallet("home", "Main", "EUR")), defaultWalletId = "home"))
            if (sentence == "打车20美元") {
                assertWithMessage(sentence).that(read.run { currency to isCurrencyUnclear }).isEqualTo("USD" to false)
            } else {
                assertWithMessage(sentence).that(read.run { currency to isCurrencyUnclear }).isEqualTo(null to true)
            }
        }
    }

    @Test
    fun `the wallet or the only one in use says which currency it is`() {
        fun read(sentence: String, default: String, vararg codes: String, added: List<String> = emptyList()) = SentenceReader().read(
            sentence, "en",
            SentenceContext(
                now = SentenceCheck.NOW, wallets = codes.map { NamedWallet(it, "My ${it.lowercase()}", it) }, defaultWalletId = default,
                currencies = (codes.toList() + added).distinct().map { NamedCurrency(it, it) }
            )
        ).run { currency to isCurrencyUnclear }

        // The wallet on the form, the only one there is, and the only currency that is added without a wallet
        assertThat(read("taxi 20 dollars", "CAD", "CAD", "USD")).isEqualTo("CAD" to false)
        assertThat(read("taxi 20 dollars", "EUR", "EUR", "AUD")).isEqualTo("AUD" to false)
        assertThat(read("taxi 20 dinars", "EUR", "EUR", added = listOf("RSD"))).isEqualTo("RSD" to false)
        // The wallet that is named comes before the one on the form
        assertThat(read("taxi 20 dollars with my usd", "CAD", "CAD", "USD")).isEqualTo("USD" to false)
        // Two of them, and nothing says which
        assertThat(read("taxi 20 dollars", "EUR", "EUR", "CAD", "USD")).isEqualTo(null to true)
        assertThat(read("taxi 20 dinars", "EUR", "EUR", added = listOf("RSD", "KWD"))).isEqualTo(null to true)
        // The words say it, and so does a name that only one currency has
        assertThat(read("taxi 20 kuwaiti dinars", "EUR", "EUR")).isEqualTo("KWD" to false)
        assertThat(read("taxi 20 euros", "USD", "USD")).isEqualTo("EUR" to false)
        assertThat(read("taxi 20", "EUR", "EUR", "CAD", "USD")).isEqualTo(null to false)
    }

    @Test
    fun `names of foreign currencies leave the description`() {
        val sentences = mapOf(
            "en" to listOf("lunch 20 malaysian ringgit", "lunch 20 thai baht", "lunch 20 japanese yen", "lunch 20 swiss francs", "lunch 20 polish zloty"), "es" to listOf("cena 20 yenes japoneses", "cena 20 francos suizos"),
            "ru" to listOf("обед 20 японских иен", "обед 20 тайских бат"), "id" to listOf("makan 20 ringgit malaysia"), "ar" to listOf("غداء 20 ين ياباني", "غداء 20 بات تايلندي"), "hi" to listOf("खाना 20 जापानी येन"),
            "fr" to listOf("dîner 20 yens japonais"), "pt" to listOf("jantar 20 ienes japoneses"), "bn" to listOf("খাবার 20 জাপানি ইয়েন"), "zh" to listOf("晚饭20马币")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertWithMessage(sentence).that(read.currency).isNotNull()
            assertWithMessage(sentence).that(read.otherKind).isNull()
            assertWithMessage(sentence).that(read.description).doesNotContain(" ")
        }
    }

    @Test
    fun `an everyday word is no currency`() {
        assertThat(SentenceReader().read("gafas de sol 20", "es", context()).run { currency to description }).isEqualTo(null to "gafas de sol")
        assertThat(SentenceReader().read("cerveza corona 3", "es", context()).run { currency to description }).isEqualTo(null to "cerveza corona")
    }

    @Test
    fun `change is no transfer, no debt and no income`() {
        val sentences = mapOf(
            "en" to listOf("taxi 17 gave 20 got back 3", "coffee 4 got 6 change"), "ar" to listOf("تاكسي 17 ورجعلي 3 الباقي", "تاكسي 17 اديته 20 رجعلي 3"), "es" to listOf("taxi 17 me devolvió 3 de cambio", "taxi 17 di 20 me devolvieron 3")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertWithMessage(sentence).that(read.otherKind).isNull()
            assertWithMessage(sentence).that(read.type).isNotEqualTo(INCOME)
        }
    }

    @Test
    fun `there are no cents where the currency has none`() = check("en", context(NamedCurrency("LBP", "LL", 0), usd)) {
        amounts("gum 50 cents" to null, "gum 50c" to null, "coffee 350000" to "350000")
    }

    @Test
    fun `a day to come is not a day in the past`() {
        val sentences = mapOf(
            "en" to listOf("lunch 12 next friday", "tea 5 tomorrow", "lunch 12 day after tomorrow", "lunch 12 the day after tomorrow"), "ar" to listOf("قهوة 5 بكرة", "قهوة 5 الجمعة الجاية"), "es" to listOf("cena 20 mañana", "cena 20 el próximo viernes"),
            "fr" to listOf("dîner 20 demain", "dîner 20 vendredi prochain"), "pt" to listOf("jantar 20 amanhã", "jantar 20 na próxima sexta"), "ru" to listOf("ужин 20 завтра", "ужин 20 в следующую пятницу"),
            "id" to listOf("makan 20 besok", "makan 20 jumat depan"), "hi" to listOf("खाना 20 अगले शुक्रवार", "खाना 20 आने वाले कल", "खाना 20 आगामी कल", "खाना 20 आनेवाला कल"), "bn" to listOf("খাবার 20 আগামী পরশু", "খাবার 20 আগামীপরশু", "খাবার 20 আগামীকাল", "খাবার 20 আগামী শুক্রবার"), "zh" to listOf("晚饭20明天", "下周五晚饭20")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertThat(sentence to read.day).isEqualTo(sentence to null)
            assertThat(sentence to read.isInFuture).isEqualTo(sentence to true)
            assertThat(sentence to read.amount?.toInt()).isIn(listOf(5, 12, 20).map { sentence to it })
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
                assertWithMessage("%s: %s", language, text).that(read.exceptionOrNull()).isNull()
                assertWithMessage("%s: %s", language, text).that(read.getOrThrow().amount?.signum() ?: 1).isEqualTo(1)
            }
        }
    }

    @Test
    fun `usual words beside a salary do not make it an expense`() {
        val sentences = mapOf(
            "en" to listOf("monthly salary 3000", "christmas bonus 500", "salary december bank 3000", "freelance project 500", "year end bonus 900", "first salary 1500", "salary advance 300", "bonus from work 200", "salary 3000 paid today"),
            "ar" to listOf("راتب الشهر 1000", "راتبي الشهري 1000", "راتبي من الشركة 1000", "راتب الشركة 1000", "راتب جديد 1000", "راتب شهر كانون الأول 1000"),
            "es" to listOf("nómina empresa 1800", "nómina de diciembre 1800", "sueldo mensual 1800"), "fr" to listOf("salaire mensuel 2000", "salaire de décembre 2000", "prime de noël 300"),
            "pt" to listOf("salário mensal 2000", "salário de dezembro 2000"), "id" to listOf("gaji bulan desember 5000", "gaji bulanan 5000", "gaji kantor 5000"), "hi" to listOf("मासिक वेतन 5000"),
            "bn" to listOf("মাসিক বেতন ৫০০০"), "zh" to listOf("公司工资3000", "这个月工资3000"), "ru" to listOf("зарплата за месяц 5000")
        )
        for ((language, list) in sentences) for (sentence in list) {
            val read = SentenceReader().read(sentence, language, context())
            assertThat(sentence to read.type).isEqualTo(sentence to INCOME)
            assertThat(sentence to read.isTypeUnsure).isEqualTo(sentence to false)
        }
    }

    @Test
    fun `when it is not clear who was paid, the reader says so`() {
        for (sentence in listOf("salary acme 3000", "husband salary 2000", "maid salary 200")) {
            assertThat(sentence to SentenceReader().read(sentence, "en", context()).run { type to isTypeUnsure }).isEqualTo(sentence to (null to true))
        }
        assertThat(SentenceReader().read("paid maid salary 200", "en", context()).run { type to isTypeUnsure }).isEqualTo(EXPENSE to false)
        assertThat(SentenceReader().read("lunch 20", "en", context()).isTypeUnsure).isFalse()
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
