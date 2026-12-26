package com.youssefsolh.personalwallet.domain.sentence

/**
 * Currencies that share a name or a sign. Which of them is meant: the one of the wallet, else the only one
 * that is in use in the app, else nobody can tell.
 */
internal object CurrencyFamilies {

    private val families: Map<String, List<String>> = mapOf(
        "dollar" to "USD CAD AUD NZD SGD HKD TWD JMD TTD BBD BZD BSD NAD FJD LRD GYD SRD XCD BMD BND KYD SBD".split(" "),
        "pound" to "GBP EGP SDG SSP SYP LBP GIP FKP SHP".split(" "),
        "euro" to listOf("EUR"),
        "crown" to "SEK NOK DKK CZK ISK".split(" "),
        "peso" to "MXN ARS COP CLP PHP UYU DOP CUP".split(" "),
        "rupee" to "INR PKR LKR NPR MUR SCR".split(" "),
        "dinar" to "KWD JOD BHD IQD LYD TND DZD RSD".split(" "),
        "dirham" to "AED MAD".split(" "),
        "riyal" to "SAR QAR OMR YER IRR".split(" "),
        "real" to listOf("BRL"),
        "ruble" to "RUB BYN".split(" "),
        "rupiah" to listOf("IDR"),
        "shekel" to listOf("ILS"),
        "taka" to listOf("BDT"),
        "yuan" to listOf("CNY"),
        "yen" to listOf("JPY"),
        "won" to "KRW KPW".split(" "),
        "franc" to "XOF XAF CHF GNF CDF RWF BIF DJF KMF XPF".split(" "),
        "lira" to "TRY LBP SYP".split(" "),
        "sol" to listOf("PEN"),
        "bolivar" to listOf("VES"),
        "boliviano" to listOf("BOB"),
        "kwanza" to listOf("AOA"),
        "metical" to listOf("MZN"),
        "escudo" to listOf("CVE"),
        "hryvnia" to listOf("UAH"),
        "tenge" to listOf("KZT"),
        "ringgit" to listOf("MYR"),
        "guarani" to listOf("PYG"),
        "colon" to listOf("CRC"),
        "quetzal" to listOf("GTQ"),
        "lempira" to listOf("HNL"),
        "cordoba" to listOf("NIO"),
        "yuan or yen" to "CNY JPY".split(" ")
    )

    /** Signs that mean the same in every language. */
    val signs: List<Pair<String, String>> = listOf(
        "$" to "dollar", "€" to "euro", "£" to "pound", "₹" to "rupee", "₽" to "ruble", "৳" to "taka", "¥" to "yuan or yen", "￥" to "yuan or yen",
        "₩" to "won", "₺" to "lira", "₴" to "hryvnia", "₸" to "tenge", "R$" to "real", "Rp" to "rupiah", "Rs" to "rupee", "S/" to "sol", "E£" to "EGP",
        "US$" to "USD", "＄" to "dollar", "﷼" to "riyal", "฿" to "THB", "₫" to "VND", "₦" to "NGN", "₱" to "PHP", "₪" to "ILS", "₾" to "GEL", "₼" to "AZN",
        "֏" to "AMD", "៛" to "KHR", "₭" to "LAK", "₮" to "MNT", "₲" to "PYG", "₡" to "CRC", "₵" to "GHS", "؋" to "AFN", "zł" to "PLN", "Kč" to "CZK",
        // Names that are the same in all languages with Latin letters
        "zloty" to "PLN", "zlotys" to "PLN", "zlotych" to "PLN", "baht" to "THB", "naira" to "NGN", "forint" to "HUF", "forints" to "HUF"
    )

    /** Of these 4 buy nothing. A number up to that is how many beside a price, whatever stands behind it: "в пекарне 2 слойки 285". */
    val withoutSmallPrices = setOf("RUB", "KZT", "AMD", "UZS", "KGS")

    /** The codes of all of them. */
    val allCodes: Set<String> = families.values.flatten().toSet()

    /** The codes that [name] can stand for: those of a family, or the code itself. */
    fun codesOf(name: String): List<String> = families[name] ?: listOf(name)
}
