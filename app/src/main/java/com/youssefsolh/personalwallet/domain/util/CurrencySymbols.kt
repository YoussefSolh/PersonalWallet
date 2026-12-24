package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import java.util.Locale

/**
 * The short symbols people know their currencies by. Android has them too, but others in every
 * version, and only for the country a phone is set to: "E£" is just "EGP" on an English phone.
 */
object CurrencySymbols {

    private class Symbols(
        /** What people write. */
        val usual: String,
        /** What they write in the country itself, where "$" needs no explanation. */
        val atHome: String = usual,
        /** Like no other currency's. */
        val clear: String = usual,
        /** In Arabic script. */
        val arabic: String? = null
    )

    /** One of the many currencies called dollar or peso: "$" at home, and with something in front elsewhere. */
    private fun dollar(abroad: String) = Symbols(usual = abroad, atHome = "$")

    /** One that shares its symbol with others: the code tells them apart. */
    private fun shared(usual: String, code: String) = Symbols(usual, clear = code)

    private fun arab(usual: String, arabic: String, clear: String = usual) = Symbols(usual, clear = clear, arabic = arabic)

    private val table: Map<String, Symbols> = mapOf(
        "AED" to arab("AED", "د.إ"),
        "AFN" to Symbols("Af", arabic = "؋"),
        "ALL" to Symbols("Lek"),
        "AMD" to Symbols("֏"),
        "ANG" to Symbols("NAf"),
        "AOA" to Symbols("Kz"),
        "ARS" to dollar("AR$"),
        "AUD" to dollar("A$"),
        "AWG" to Symbols("Afl"),
        "AZN" to Symbols("₼"),
        "BAM" to Symbols("KM"),
        "BBD" to dollar("Bds$"),
        "BDT" to Symbols("৳"),
        "BHD" to arab("BD", "د.ب"),
        "BIF" to Symbols("FBu"),
        "BMD" to dollar("BD$"),
        "BND" to dollar("B$"),
        "BOB" to shared("Bs", "BOB"),
        "BRL" to Symbols("R$"),
        "BSD" to dollar("BSD"),
        "BTN" to Symbols("Nu"),
        "BWP" to Symbols("P", clear = "BWP"),
        "BYN" to shared("Br", "BYN"),
        "BZD" to dollar("BZ$"),
        "CAD" to dollar("CA$"),
        "CDF" to Symbols("FC"),
        "CHF" to Symbols("CHF"),
        "CLP" to dollar("CLP$"),
        "CNY" to Symbols("CN¥", atHome = "¥"),
        "COP" to dollar("COL$"),
        "CRC" to Symbols("₡"),
        "CUP" to dollar("CUP$"),
        "CVE" to Symbols("Esc"),
        "CZK" to Symbols("Kč"),
        "DJF" to Symbols("Fdj"),
        "DKK" to shared("kr", "DKK"),
        "DOP" to Symbols("RD$"),
        "DZD" to arab("DA", "د.ج"),
        "EGP" to arab("E£", "ج.م"),
        "ERN" to Symbols("Nfk"),
        "ETB" to shared("Br", "ETB"),
        "EUR" to Symbols("€"),
        "FJD" to dollar("FJ$"),
        "FKP" to Symbols("FK£", atHome = "£"),
        "GBP" to Symbols("£", clear = "UK£"),
        "GEL" to Symbols("₾"),
        "GHS" to Symbols("GH₵"),
        "GIP" to Symbols("GIP", atHome = "£"),
        "GMD" to Symbols("D", clear = "GMD"),
        "GNF" to Symbols("FG"),
        "GTQ" to Symbols("Q", clear = "GTQ"),
        "GYD" to dollar("G$"),
        "HKD" to Symbols("HK$"),
        "HNL" to shared("L", "HNL"),
        "HTG" to Symbols("G", clear = "HTG"),
        "HUF" to Symbols("Ft"),
        "IDR" to Symbols("Rp"),
        "ILS" to Symbols("₪"),
        "INR" to Symbols("₹"),
        "IQD" to arab("IQD", "د.ع"),
        "IRR" to arab("IRR", "ر.إ"),
        "ISK" to shared("kr", "ISK"),
        "JMD" to dollar("J$"),
        "JOD" to arab("JD", "د.أ"),
        "JPY" to Symbols("¥", clear = "JP¥"),
        "KES" to Symbols("KSh"),
        "KGS" to Symbols("сом"),
        "KHR" to Symbols("៛"),
        "KMF" to Symbols("CF"),
        "KPW" to Symbols("KPW", atHome = "₩"),
        "KRW" to Symbols("₩"),
        "KWD" to arab("KD", "د.ك"),
        "KYD" to dollar("CI$"),
        "KZT" to Symbols("₸"),
        "LAK" to Symbols("₭"),
        "LBP" to arab("LL", "ل.ل"),
        "LKR" to shared("Rs", "LKR"),
        "LRD" to dollar("L$"),
        "LSL" to Symbols("M", clear = "LSL"),
        "LYD" to arab("LD", "د.ل"),
        "MAD" to arab("DH", "د.م"),
        "MDL" to shared("L", "MDL"),
        "MGA" to Symbols("Ar"),
        "MKD" to Symbols("ден"),
        "MMK" to shared("K", "MMK"),
        "MNT" to Symbols("₮"),
        "MOP" to Symbols("MOP$"),
        "MRU" to arab("UM", "أ.م"),
        "MUR" to shared("Rs", "MUR"),
        "MVR" to Symbols("Rf"),
        "MWK" to Symbols("MK"),
        "MXN" to dollar("MX$"),
        "MYR" to Symbols("RM"),
        "MZN" to Symbols("MT"),
        "NAD" to dollar("N$"),
        "NGN" to Symbols("₦"),
        "NIO" to Symbols("C$"),
        "NOK" to shared("kr", "NOK"),
        "NPR" to shared("Rs", "NPR"),
        "NZD" to dollar("NZ$"),
        "OMR" to arab("OMR", "ر.ع"),
        "PAB" to Symbols("B/."),
        "PEN" to Symbols("S/"),
        "PGK" to shared("K", "PGK"),
        "PHP" to Symbols("₱"),
        "PKR" to shared("Rs", "PKR"),
        "PLN" to Symbols("zł"),
        "PYG" to Symbols("₲"),
        "QAR" to arab("QR", "ر.ق"),
        "RON" to Symbols("lei"),
        "RSD" to Symbols("RSD"),
        "RUB" to Symbols("₽"),
        "RWF" to Symbols("FRw"),
        "SAR" to arab("SR", "ر.س", clear = "SAR"),
        "SBD" to dollar("SI$"),
        "SCR" to shared("SR", "SCR"),
        "SDG" to arab("SDG", "ج.س"),
        "SEK" to shared("kr", "SEK"),
        "SGD" to dollar("S$"),
        "SHP" to Symbols("SHP", atHome = "£"),
        "SLE" to Symbols("Le"),
        "SOS" to Symbols("SOS"),
        "SRD" to dollar("Sr$"),
        "SSP" to Symbols("SSP"),
        "STN" to Symbols("Db"),
        "SYP" to arab("LS", "ل.س"),
        "SZL" to Symbols("E", clear = "SZL"),
        "THB" to Symbols("฿"),
        "TJS" to Symbols("SM"),
        "TMT" to Symbols("TMT"),
        "TND" to arab("DT", "د.ت"),
        "TOP" to Symbols("T$"),
        "TRY" to Symbols("₺"),
        "TTD" to dollar("TT$"),
        "TWD" to dollar("NT$"),
        "TZS" to Symbols("TSh"),
        "UAH" to Symbols("₴"),
        "UGX" to Symbols("USh"),
        "USD" to dollar("US$"),
        "UYU" to dollar("\$U"),
        "UZS" to Symbols("soʻm"),
        "VES" to shared("Bs", "VES"),
        "VND" to Symbols("₫"),
        "VUV" to Symbols("VT"),
        "WST" to Symbols("WS$"),
        "XAF" to shared("FCFA", "XAF"),
        "XCD" to dollar("EC$"),
        "XCG" to Symbols("Cg"),
        "XOF" to shared("F\u00A0CFA", "XOF"),
        "XPF" to Symbols("FCFP"),
        "YER" to arab("YER", "ر.ي"),
        "ZAR" to Symbols("R", clear = "ZAR"),
        "ZMW" to shared("K", "ZMW"),
        "ZWG" to Symbols("ZiG")
    )

    /** The currencies that are in use somewhere today. The Antillean guilder is gone since 2025. */
    val codes: Set<String> get() = table.keys - "ANG"

    /**
     * The symbol for someone who speaks the language of [locale] and lives in its country, where
     * people pay with [local].
     */
    fun of(code: String, locale: Locale, local: String? = CurrencyCatalog.codeForCountry(locale.country)): String {
        val symbols = table[code] ?: return fromSystem(code, locale)
        if (symbols.arabic != null && locale.language == "ar") return symbols.arabic
        return when {
            code == local -> symbols.atHome
            // In China "¥" is the yuan, so the yen needs its longer symbol there
            symbols.usual == table[local]?.atHome -> symbols.clear
            else -> symbols.usual
        }
    }

    private fun fromSystem(code: String, locale: Locale): String =
        runCatching { java.util.Currency.getInstance(code).getSymbol(locale) }.getOrNull()
            ?.filterNot(MoneyStyle::isInvisible)?.trim()?.ifEmpty { null } ?: code

    /** A symbol that stands for this currency only. */
    fun clear(code: String): String = table[code]?.clear ?: code

    /** Whether a reader takes the two for the same symbol. */
    fun looksLike(symbol: String, other: String): Boolean = comparable(symbol) == comparable(other)

    /** What is left of a symbol when differences are taken out that nobody notices: "Rs." and "Rs" are the same. */
    fun comparable(symbol: String): String =
        symbol.filterNot { it == '.' || it.isWhitespace() || MoneyStyle.isInvisible(it) }.lowercase(Locale.ROOT)
}

/**
 * Decides what amounts in each of these currencies are written with. It is the symbol stored
 * with the currency, which the user can change, unless two of them have the same one. Then
 * nobody could tell which is meant, and each of those gets a symbol of its own, or its code.
 */
fun List<Currency>.withShownSymbols(): List<Currency> {
    val choices = associateTo(mutableMapOf()) { currency ->
        currency.code to listOf(currency.symbol, CurrencySymbols.clear(currency.code), currency.code)
            .filter { it.isNotBlank() }.distinct()
    }
    // A clearer symbol can be the one of a third currency, so look again after every change
    do {
        val uses = choices.values.groupingBy { CurrencySymbols.comparable(it.first()) }.eachCount()
        val unclear = choices.filterValues { it.size > 1 && uses.getValue(CurrencySymbols.comparable(it.first())) > 1 }
        unclear.forEach { (code, symbols) -> choices[code] = symbols.drop(1) }
    } while (unclear.isNotEmpty())
    return map { currency ->
        currency.copy(clearSymbol = choices.getValue(currency.code).first().takeIf { it != currency.symbol })
    }
}
