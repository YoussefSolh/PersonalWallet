package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import com.youssefsolh.personalwallet.domain.sentence.OtherKind.DEBT
import com.youssefsolh.personalwallet.domain.sentence.OtherKind.TRANSFER
import org.junit.Test

/** The eight languages besides English and Arabic, with the wallets, currencies and separators people there have. */
class OtherLanguagesTest {

    private fun check(language: String, context: SentenceContext, test: SentenceCheck.() -> Unit) = SentenceCheck(language, context).apply(test).done()

    @Test
    fun spanish() = check(
        "es",
        SentenceCheck.context(
            NamedWallet("cash", "Efectivo", "EUR"), NamedWallet("card", "Tarjeta BBVA", "EUR"),
            categories = SentenceCheck.expenses("coffee" to "Café y snacks", "groceries" to "Supermercado", "food" to "Comida") + SentenceCheck.income("income_salary" to "Salario"),
            currencies = listOf(NamedCurrency("EUR", "€")), decimalSeparator = ',', groupingSeparator = '.'
        )
    ) {
        expect("café 3,50 ayer efectivo", "3.50", "café", 1, "cash", category = "coffee")
        expect("ayer pagué 25 euros por la cena con Tarjeta BBVA", "25.00", "la cena", 1, "card", "EUR", EXPENSE)
        expect("supermercado leche y pan 12,40 #casa", "12.40", "leche y pan", category = "groceries", tags = listOf("casa"))
        amounts(
            "2 cafés 7" to "7.00", "autobús 42 1,50" to "1.50", "alquiler 1.200" to "1200.00", "cena tres con cincuenta" to "3.50", "cena veinticinco euros" to "25.00",
            "alquiler ochocientos cincuenta" to "850.00", "coche dos mil quinientos euros" to "2500.00", "moto mil doscientos" to "1200.00", "zapatos 60 en vez de 80" to "60.00", "chicle ,99" to "0.99", "café uno cincuenta" to "1.50", "café tres cincuenta" to "3.50", "café 3 euros y 50" to "3.50", "cena 20 y 3 de propina" to null, "cena 30 o 40" to null,
            "cena entre 30 y 40" to null, "cena 30 más propina" to null, "un café" to null, "un café 2" to "2.00", "80 céntimos chicle" to "0.80", "cena 3 euros con 50" to "3.50",
            "cena a las 9 45" to "45.00", "treinta y cinco gasolina" to "35.00", "3 noches de hotel 240" to "240.00", "talla 42 zapatos 60" to "60.00", "taxi 15" to "15.00",
            "100 mil alquiler" to "100000.00", "cena 12 euros y medio" to "12.50", "cena 20 el lunes" to "20.00", "cena 20 hoy" to "20.00", "camiseta 2 x 9" to null
        )
        days(
            "cena 20 hoy" to 0, "cena 20 anteayer" to 2, "cena 20 el lunes" to 2, "cena 20 el viernes pasado" to 5, "cena 20 el 5" to 11, "cena 20 el 5 de diciembre" to 11,
            "cena 20 hace 3 días" to 3, "cena 20 hace una semana" to 7, "cena 20 mañana" to null, "cena 20 5/12" to 11, "cena 20" to null, "cena 20 anoche" to 1
        )
        types("cobré 1200" to INCOME, "salario 1500" to INCOME, "recibí 50 de mamá" to INCOME, "compré pan 2" to null, "me devolvieron 20" to INCOME)
        others("transferí 50 a ahorros" to TRANSFER, "le presté 20 a Juan" to DEBT, "comisión por transferencia 3" to null, "envié 50 a Tarjeta BBVA" to TRANSFER)
    }

    @Test
    fun french() = check(
        "fr",
        SentenceCheck.context(
            NamedWallet("cash", "Espèces", "EUR"), NamedWallet("card", "Carte Bleue", "EUR"),
            categories = SentenceCheck.expenses("coffee" to "Cafés et en-cas", "groceries" to "Courses") + SentenceCheck.income("income_salary" to "Salaire"),
            currencies = listOf(NamedCurrency("EUR", "€")), decimalSeparator = ',', groupingSeparator = '\u202F'
        )
    ) {
        expect("café 3,50 hier espèces", "3.50", "café", 1, "cash", category = "coffee")
        expect("j'ai payé 25 euros pour le dîner avec ma carte bleue avant-hier", "25.00", "le dîner", 2, "card", "EUR", EXPENSE)
        amounts(
            "2 cafés 7" to "7.00", "bus 42 1,50" to "1.50", "loyer 1 200" to "1200.00", "loyer 1 200,50 hier" to "1200.50", "dîner vingt-cinq euros" to "25.00",
            "courses quatre-vingt-dix-sept euros" to "97.00", "courses soixante et onze" to "71.00", "courses soixante-quinze euros" to "75.00", "loyer huit cent cinquante" to "850.00",
            "voiture deux mille cinq cents" to "2500.00", "courses quatre vingt" to "80.00", "café trois euros cinquante" to "3.50", "café 3€50" to "3.50", "café 3 euros et 50 centimes" to "3.50",
            "chaussures 60 au lieu de 80" to "60.00", "chewing-gum ,99" to "0.99", "3€50 un café" to "3.50", "vol AF 245 350" to null, "bus 42 3" to "3.00", "café un cinquante" to "1.50", "dîner entre 30 et 40" to null, "dîner 30 ou 40" to null, "dîner 30 plus pourboire" to null, "un café" to null, "un café 2" to "2.00", "dîner à 20h 45" to "45.00",
            "3 nuits d'hôtel 240" to "240.00", "pointure 42 chaussures 60" to "60.00", "gomme 80 centimes" to "0.80", "deux euros et demi" to "2.50", "taxi 15 lundi" to "15.00",
            "pain 12 aujourd'hui" to "12.00", "pain 3,50 cinq fois" to "3.50"
        )
        days(
            "pain 2 aujourd'hui" to 0, "pain 2 lundi dernier" to 2, "pain 2 le 5" to 11, "pain 2 le 5 décembre" to 11, "loyer 900 le 1er décembre" to 15,
            "pain 2 il y a 3 jours" to 3, "pain 2 il y a une semaine" to 7, "pain 2 demain" to null, "pain 2 hier soir" to 1, "pain 9 05/12" to 11, "pain 2" to null
        )
        types("payé avec chèque 20" to null, "salaire 1500" to INCOME, "j'ai reçu 50 de mamie" to INCOME, "acheté du pain 2" to null, "remboursement 20" to INCOME)
        others("virement 50 vers épargne" to TRANSFER, "prêté 20 à Jean" to DEBT, "frais de virement 3" to null, "Jean me doit 20" to DEBT)
    }

    @Test
    fun portuguese() = check(
        "pt",
        SentenceCheck.context(
            NamedWallet("cash", "Dinheiro", "BRL"), NamedWallet("bank", "Nubank", "BRL"),
            categories = SentenceCheck.expenses("coffee" to "Café e lanches", "groceries" to "Supermercado") + SentenceCheck.income("income_salary" to "Salário"),
            currencies = listOf(NamedCurrency("BRL", "R$")), decimalSeparator = ',', groupingSeparator = '.'
        )
    ) {
        expect("café 3,50 ontem dinheiro", "3.50", "café", 1, "cash", category = "coffee")
        expect("paguei 25 reais no almoço com Nubank anteontem", "25.00", "almoço", 2, "bank", "BRL", EXPENSE)
        amounts(
            "2 cafés 7" to "7.00", "ônibus 42 4,40" to "4.40", "aluguel 1.200" to "1200.00", "almoço R$ 25,90" to "25.90", "almoço R$25" to "25.00", "almoço vinte e cinco reais" to "25.00",
            "café três e cinquenta" to "3.50", "aluguel mil e duzentos" to "1200.00", "aluguel dois mil e quinhentos reais" to "2500.00", "mercado cento e vinte" to "120.00",
            "sapatos 60 em vez de 80" to "60.00", "bala ,99" to "0.99", "fatura 120" to "120.00", "café um e cinquenta" to "1.50", "jantar 30 ou 40" to null, "jantar entre 30 e 40" to null, "jantar 30 mais gorjeta" to null, "um café" to null, "um café 5" to "5.00", "bala 50 centavos" to "0.50",
            "3 noites de hotel 240" to "240.00", "jantar às 8 90" to "90.00", "lanche 12 reais e 50 centavos" to "12.50", "carro 20 mil" to "20000.00", "taxi 15 na sexta" to "15.00",
            "pão 12 hoje" to "12.00", "jantar trezentos e cinquenta" to "350.00", "pão cinco reais e meio" to "5.50"
        )
        days(
            "pão 2 hoje" to 0, "pão 2 na segunda" to 2, "pão 2 segunda-feira" to 2, "segunda mão livro 20" to null, "pão 2 sexta passada" to 5, "pão 2 quinta passada" to 6, "pão 2 dia 5" to 11, "pão 2 no dia 5 de dezembro" to 11,
            "pão 2 em 5 de dezembro" to 11, "pão 2 há 3 dias" to 3, "pão 2 há uma semana" to 7, "pão 2 amanhã" to null, "pão 2 ontem à noite" to 1, "pão 9 5/12" to 11
        )
        types("salário 1500" to INCOME, "recebi 50 da vovó" to INCOME, "comprei pão 2" to null, "vendi a bicicleta 200" to INCOME)
        others("transferi 50 para a poupança" to TRANSFER, "emprestei 20 pro João" to DEBT, "taxa de transferência 3" to null, "saquei 100" to TRANSFER)
    }

    @Test
    fun russian() = check(
        "ru",
        SentenceCheck.context(
            NamedWallet("cash", "Наличные", "RUB"), NamedWallet("card", "Карта", "RUB"),
            categories = SentenceCheck.expenses("coffee" to "Кофе и перекусы", "groceries" to "Продукты") + SentenceCheck.income("income_salary" to "Зарплата"),
            currencies = listOf(NamedCurrency("RUB", "₽")), decimalSeparator = ',', groupingSeparator = '\u00A0'
        )
    ) {
        expect("кофе 350 вчера наличными", "350.00", "кофе", 1, "cash", category = "coffee")
        expect("купил хлеб за 45,50 руб картой в пятницу", "45.50", "хлеб", 5, "card", "RUB", EXPENSE)
        amounts(
            "2 кофе 700" to "700.00", "автобус 42 57" to "57.00", "аренда 35 000" to "35000.00", "аренда 35 тысяч" to "35000.00", "обед двести пятьдесят рублей" to "250.00",
            "обед триста сорок пять" to "345.00", "ноутбук две с половиной тысячи" to "2500.00", "ноутбук полторы тысячи" to "1500.00", "кофе 150р" to "150.00", "кофе 150 р." to "150.00",
            "ботинки 6000 вместо 8000" to "6000.00", "рейс 245 3500" to "3500.00", "ужин 1000 и чаевые 100" to null, "ужин 1000 или 1200" to null, "ужин от 1000 до 1200" to null, "ужин 1000 плюс чаевые" to null, "один кофе" to null, "жвачка 100 рублей 50 копеек" to "100.50", "обед в 14 500" to null,
            "отель 3 ночи 9000" to "9000.00", "ботинки 42 размер 6000" to "6000.00", "сахар 2 кг 160" to "160.00", "5к ремонт" to "5000.00", "обед 300 сегодня" to "300.00", "такси 400 в среду" to "400.00"
        )
        days(
            "обед 300 сегодня" to 0, "обед 300 позавчера" to 2, "обед 300 в понедельник" to 2, "обед 300 5 декабря" to 11, "обед 300 5-го" to 11, "обед 300 5 числа" to 11,
            "обед 300 3 дня назад" to 3, "обед 300 неделю назад" to 7, "обед 300 завтра" to null, "обед 300 05.12.2026" to 11, "обед 300 05.12" to 11, "обед 300" to null
        )
        types("зарплата 90000" to INCOME, "получил 500 от бабушки" to INCOME, "купила хлеб 50" to null, "+500" to INCOME)
        others("перевёл 500 на сбережения" to TRANSFER, "дал в долг Ивану 500" to DEBT, "комиссия за перевод 50" to null, "снял 5000" to TRANSFER)
    }

    @Test
    fun indonesian() = check(
        "id",
        SentenceCheck.context(
            NamedWallet("cash", "Tunai", "IDR"), NamedWallet("gopay", "GoPay", "IDR"),
            categories = SentenceCheck.expenses("coffee" to "Kopi & camilan", "food" to "Makan & minum") + SentenceCheck.income("income_salary" to "Gaji"),
            currencies = listOf(NamedCurrency("IDR", "Rp", 0)), decimalSeparator = ',', groupingSeparator = '.'
        )
    ) {
        expect("kopi 25.000 kemarin tunai", "25000", "kopi", 1, "cash", category = "coffee")
        expect("beli bensin 50 ribu pakai gopay tadi pagi", "50000", "bensin", 0, "gopay", type = EXPENSE)
        amounts(
            "kopi 25rb" to "25000", "kopi 25 rb" to "25000", "kopi 25k" to "25000", "laptop 7,5 juta" to "7500000", "laptop 2jt" to "2000000", "kos 1,5jt" to "1500000", "makan Rp 35.000" to "35000",
            "makan Rp35.000,00" to "35000", "makan dua puluh lima ribu" to "25000", "makan seratus lima puluh ribu rupiah" to "150000", "parkir lima belas ribu" to "15000",
            "laptop dua setengah juta" to "2500000", "kopi sepuluh ribu" to "10000", "pulsa seratus ribu" to "100000", "2 kopi 50.000" to "50000", "bus 42 3500" to "3500", "2 kg beras 30rb" to "30000",
            "sepatu 60rb bukan 80rb" to "60000", "makan 45rb jam 8.30" to "45000", "makan jam 8.30 45rb" to "45000", "penerbangan GA 245 350" to "350", "faktur 50rb" to "50000", "makan 20rb atau 30rb" to null, "makan antara 20rb dan 30rb" to null, "makan 20rb plus tip" to null, "parkir goceng" to "5000", "makan jam 8 45rb" to "45000", "makan 45rb hari ini" to "45000",
            "hotel 3 malam 900rb" to "900000", "kopi 3.5" to null, "makan 45 ribu hari jumat" to "45000", "pulsa seribu lima ratus" to "1500"
        )
        days(
            "makan 20rb hari ini" to 0, "makan 20rb kemarin lusa" to 2, "makan 20rb hari senin" to 2, "makan 20rb jumat lalu" to 5, "makan 20rb hari minggu" to 3, "makan 20rb tanggal 5" to 11,
            "makan 20rb 5 desember" to 11, "makan 20rb 3 hari lalu" to 3, "makan 20rb 3 hari yang lalu" to 3, "makan 20rb seminggu lalu" to 7, "makan 20rb minggu" to 3, "makan 20rb minggu lalu" to null, "makan 20rb barusan" to null, "makan 20rb besok" to null, "makan 20rb 5/12" to 11
        )
        types("gaji 5 juta" to INCOME, "terima 50 ribu dari nenek" to INCOME, "beli roti 10rb" to null, "jual sepeda 500rb" to INCOME)
        others("transfer 500rb ke tabungan" to TRANSFER, "pinjamkan 50rb ke Budi" to DEBT, "biaya transfer 6500" to null, "kirim 50rb ke gopay" to TRANSFER)
    }

    @Test
    fun hindi() = check(
        "hi",
        SentenceCheck.context(
            NamedWallet("cash", "नकद", "INR"), NamedWallet("bank", "एसबीआई बैंक", "INR"),
            categories = SentenceCheck.expenses("coffee" to "कॉफ़ी और स्नैक्स", "groceries" to "राशन और किराना") + SentenceCheck.income("income_salary" to "वेतन"),
            currencies = listOf(NamedCurrency("INR", "₹"))
        )
    ) {
        expect("कॉफी 50 कल नकद", "50.00", "कॉफी", 1, "cash", category = "coffee")
        expect("कल पेट्रोल पर 500 रुपये खर्च किए", "500.00", "पेट्रोल", 1, currency = "INR", type = EXPENSE)
        amounts(
            "चाय ₹20" to "20.00", "चाय २० रुपये" to "20.00", "2 चाय 40" to "40.00", "बस 42 15" to "15.00", "किराया 12,500" to "12500.00", "किराया 1,20,000" to "120000.00", "सब्जी डेढ़ सौ रुपये" to "150.00",
            "सब्जी ढाई सौ" to "250.00", "सब्जी साढ़े तीन सौ रुपये" to "350.00", "किराया पांच हजार दो सौ" to "5200.00", "किराया पच्चीस हज़ार रुपये" to "25000.00", "सब्जी सवा सौ" to "125.00", "फ़ोन 15 हजार" to "15000.00",
            "जूते 800 के बजाय 600" to null, "खाना 300 और टिप 50" to null, "खाना 300 और 50 टिप" to null, "खाना 300 या 400" to null, "खाना 300 से 400" to null, "एक चाय" to null, "2 किलो चावल 160" to "160.00", "खाना 8 बजे 250" to "250.00", "गाड़ी 2 लाख" to "200000.00", "खाना 250 आज" to "250.00",
            "खाना पचास रुपये पचास पैसे" to "50.50", "खाना 250 सोमवार को" to "250.00", "नब्बे रुपये दूध" to "90.00"
        )
        days(
            "खाना 250 आज" to 0, "खाना 250 कल" to 1, "खाना 250 परसों" to 2, "खाना 250 सोमवार को" to 2, "खाना 250 पिछले शुक्रवार" to 5, "खाना 250 5 दिसंबर को" to 11, "खाना 250 5 तारीख को" to 11,
            "खाना 250 3 दिन पहले" to 3, "खाना 250 एक हफ्ते पहले" to 7, "खाना 250" to null
        )
        types("वेतन 50000" to INCOME, "दादी से 500 मिले" to INCOME, "दूध खरीदा 60" to null)
        others("500 रुपये ट्रांसफर किए" to TRANSFER, "राम को 500 उधार दिए" to DEBT, "ट्रांसफर शुल्क 5" to null)
    }

    @Test
    fun bengali() = check(
        "bn",
        SentenceCheck.context(
            NamedWallet("cash", "নগদ", "BDT"), NamedWallet("bkash", "বিকাশ", "BDT"),
            categories = SentenceCheck.expenses("coffee" to "কফি ও নাশতা", "groceries" to "মুদি ও বাজার") + SentenceCheck.income("income_salary" to "বেতন"),
            currencies = listOf(NamedCurrency("BDT", "৳"))
        )
    ) {
        expect("কফি ৫০ গতকাল নগদ", "50.00", "কফি", 1, "cash", category = "coffee")
        expect("আজ রিকশা ভাড়া ৬০ টাকা বিকাশে", "60.00", "রিকশা ভাড়া", 0, "bkash", "BDT")
        amounts(
            "চা ৳20" to "20.00", "চা ২০টাকা" to "20.00", "২ কাপ চা ৪০" to "40.00", "বাস ৪২ ১৫" to "15.00", "ভাড়া ১২,৫০০" to "12500.00", "বাজার দেড়শ টাকা" to "150.00", "বাজার আড়াইশো টাকা" to "250.00",
            "বাজার সাড়ে তিনশ টাকা" to "350.00", "ভাড়া পাঁচ হাজার দুইশ টাকা" to "5200.00", "ভাড়া পঁচিশ হাজার" to "25000.00", "ফোন ১৫ হাজার" to "15000.00", "জুতা ৮০০ টাকার বদলে ৬০০" to null, "খাবার ৩০০ আর টিপস ৫০" to null, "খাবার ৩০০ বা ৪০০" to null,
            "একটা চা" to null, "২ কেজি চাল ১৬০" to "160.00", "খাবার পঞ্চাশ টাকায়" to "50.00", "খাবার ২৫০ আজ" to "250.00", "৩টা ডিম ৩৬ টাকা" to "36.00", "খাবার একশ বিশ টাকা" to "120.00"
        )
        days(
            "খাবার ২৫০ আজ" to 0, "খাবার ২৫০ পরশু" to 2, "খাবার ২৫০ সোমবার" to 2, "খাবার ২৫০ গত শুক্রবার" to 5, "খাবার ২৫০ ৫ ডিসেম্বর" to 11, "খাবার ২৫০ ৫ তারিখে" to 11, "খাবার ২৫০ ৫ই ডিসেম্বর" to 11,
            "খাবার ২৫০ ৩ দিন আগে" to 3, "খাবার ২৫০ এক সপ্তাহ আগে" to 7, "খাবার ২৫০" to null
        )
        types("উপহারের দোকান ৫০" to null, "বেতন ৫০০০০" to INCOME, "দাদির কাছ থেকে ৫০০ টাকা পেয়েছি" to INCOME, "দুধ কিনেছি ৬০" to null)
        others("৫০০ টাকা ট্রান্সফার করেছি" to TRANSFER, "রহিমকে ৫০০ টাকা ধার দিয়েছি" to DEBT, "ট্রান্সফার ফি ৫" to null)
    }

    @Test
    fun chinese() = check(
        "zh",
        SentenceCheck.context(
            NamedWallet("cash", "现金", "CNY"), NamedWallet("wechat", "微信", "CNY"),
            categories = SentenceCheck.expenses("coffee" to "咖啡零食", "food" to "餐饮", "transport" to "交通") + SentenceCheck.income("income_salary" to "工资"),
            currencies = listOf(NamedCurrency("CNY", "¥"))
        )
    ) {
        expect("咖啡3.5元昨天现金", "3.50", "咖啡", 1, "cash", "CNY")
        expect("昨天用微信买了水果花了25块", "25.00", "水果", 1, "wechat", "CNY", EXPENSE)
        expect("昨天早餐12元", "12.00", "早餐", 1, currency = "CNY")
        expect("鲜花30", "30.00", "鲜花")
        expect("花店20元", "20.00", "花店", currency = "CNY")
        expect("交通 6", "6.00", "交通", category = "transport")
        amounts(
            "午饭二十五块" to "25.00", "午饭三十五" to "35.00", "咖啡三块五" to "3.50", "咖啡3块5" to "3.50", "5元5角" to "5.50", "房租两千五百元" to "2500.00", "房租三千" to "3000.00",
            "手机一万二千元" to "12000.00", "晚饭一百二十块" to "120.00", "两杯咖啡40" to "40.00", "2杯咖啡40元" to "40.00", "三明治15" to "15.00", "42路公交2块" to "2.00", "鞋600而不是800" to "600.00", "晚饭一百五" to "150.00", "手机两万三" to "23000.00", "房租三千五" to "3500.00", "晚饭一百零五元" to "105.00", "20打车" to "20.00", "晚饭100或者120" to null,
            "晚饭100到120" to null, "一杯咖啡" to null, "午饭30今天" to "30.00", "晚上8点打车35" to "35.00", "苹果2斤12元" to "12.00", "午饭¥28" to "28.00", "车2万" to "20000.00", "午饭共花了56元" to "56.00",
            "八毛钱口香糖" to "0.80", "午饭100加小费" to null, "午饭1,200" to "1200.00", "午饭十块" to "10.00", "午饭十五" to "15.00"
        )
        days(
            "午饭30今天" to 0, "午饭30前天" to 2, "午饭30星期一" to 2, "周五午饭30" to 5, "上周日午饭30" to 3, "午饭30 12月5日" to 11, "5号午饭30" to 11, "三天前午饭30" to 3, "3天前午饭30" to 3, "午饭30" to null,
            "明天午饭30" to null, "十二月五号午饭30" to 11, "2025年12月5日午饭30" to 376
        )
        types("工资8000" to INCOME, "收到红包200" to INCOME, "买水果30" to null)
        others("转账500到储蓄" to TRANSFER, "借给小明500" to DEBT, "转账手续费5" to null)
    }

    @Test
    fun `every language has words, and those that reached the goal are offered`() {
        for (language in LANGUAGES_WITH_WORDS) assertWithMessage(language).that(SentenceWords.of(language)).isNotNull()
        assertThat(SentenceWords.isOffered("in")).isTrue()
        assertThat(SentenceWords.isOffered("de")).isFalse()
        // Its rules are there and are tested, but it missed the third exam
        assertThat(LANGUAGES_WITH_WORDS - SentenceWords.offered).containsExactly("ru")
        assertThat(SentenceReader().read("Kaffee 3,50", "de", SentenceContext(now = 0)).amount).isNull()
    }
}
