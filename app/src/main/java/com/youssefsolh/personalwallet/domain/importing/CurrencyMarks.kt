package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import java.util.Locale

/**
 * Recognises a currency by its code or its sign. Some signs stand for many currencies: "$" is the
 * [preferred] one if that is a dollar or a peso, else the US dollar.
 */
internal class CurrencyMarks(
    private val preferred: String,
    /** The currencies of the app, whose symbols may be the user's own. */
    currencies: List<Currency> = emptyList()
) {
    private val known = currencies.associate { plain(it.symbol) to it.code }

    /** For a column of currencies, where three letters are a code even if it is none in use. */
    fun inColumn(text: String): String? = code(text)?.takeIf { it.length == 3 } ?: ofMark(text)

    /** For what stands next to an amount or in a heading. */
    fun ofMark(text: String): String? {
        val code = code(text)
        if (code != null && (code == preferred || CurrencyCatalog.find(code, Locale.ROOT) != null)) return code
        val mark = plain(text)
        if (mark.isEmpty()) return null
        val codes = signs[mark]?.split(' ') ?: return known[mark]
        return if (preferred in codes) preferred else known[mark] ?: codes.first()
    }

    /** The currency that a column name gives in "Amount (EUR)" or "Betrag in €". */
    fun inName(name: String): String? =
        name.split(' ', '(', ')', '[', ']', '/', '（', '）').filter { it.isNotEmpty() && it != name }.firstNotNullOfOrNull { ofMark(it) }
            // "CAD$"
            ?: name.trim().takeIf { it.endsWith('$') }?.dropLast(1)?.let(::code)?.let(::ofMark)

    private fun code(text: String): String? =
        text.trim().uppercase(Locale.ROOT).takeIf { it.length == 3 && it.all { char -> char in 'A'..'Z' } }

    private companion object {
        fun plain(mark: String): String = mark.lowercase(Locale.ROOT).filterNot { it.isWhitespace() || it.category == CharCategory.FORMAT }.trimEnd('.')

        val signs = mapOf(
            "$" to "USD CAD AUD NZD SGD HKD TWD MXN ARS CLP COP UYU DOP", "us$" to "USD", "r$" to "BRL", "€" to "EUR",
            "£" to "GBP EGP LBP SYP SDG", "¥" to "JPY CNY", "￥" to "CNY JPY", "元" to "CNY TWD HKD", "円" to "JPY", "₹" to "INR",
            "rs" to "INR PKR LKR NPR MUR", "₨" to "INR PKR LKR NPR MUR", "৳" to "BDT", "₽" to "RUB", "руб" to "RUB", "р" to "RUB",
            "₴" to "UAH", "грн" to "UAH", "₸" to "KZT", "₺" to "TRY", "tl" to "TRY", "₪" to "ILS", "₩" to "KRW", "₫" to "VND", "đ" to "VND",
            "฿" to "THB", "₱" to "PHP", "rp" to "IDR", "rm" to "MYR", "₦" to "NGN", "zł" to "PLN", "kč" to "CZK", "ft" to "HUF",
            "kr" to "SEK NOK DKK ISK", "fr" to "CHF", "sr" to "SAR", "dhs" to "AED", "د.إ" to "AED", "ر.س" to "SAR", "ريال" to "SAR QAR OMR YER",
            "ج.م" to "EGP", "د.ج" to "DZD", "د.م" to "MAD", "د.ت" to "TND", "د.ك" to "KWD", "د.ع" to "IQD", "د.أ" to "JOD", "د.ا" to "JOD",
            "د.ب" to "BHD", "ر.ع" to "OMR", "ر.ق" to "QAR", "ر.ي" to "YER", "ل.ل" to "LBP", "ل.س" to "SYP", "د.ل" to "LYD", "ج.س" to "SDG"
        )
    }
}
