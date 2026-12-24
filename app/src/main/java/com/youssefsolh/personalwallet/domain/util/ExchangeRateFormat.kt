package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Currency
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** More digits than the service gives would only be noise from the division. */
private val ONLINE_RATE_DIGITS = MathContext(10, RoundingMode.HALF_UP)

/**
 * What one unit of the currency [base] is in the currency [code]. The service counts all its
 * rates from one currency, which can be a third. Null when it does not know both.
 */
fun Map<String, BigDecimal>.rateBetween(base: String, code: String): BigDecimal? {
    val baseRate = this[base] ?: return null
    return this[code]?.divide(baseRate, Currency.RATE_PRECISION)?.round(ONLINE_RATE_DIGITS)?.stripTrailingZeros()
        ?.takeIf { it.isStorable() }
}

/** Reads the answer of ExchangeRate-API's open access endpoint. */
object ExchangeRateFormat {
    private val CODE = Regex("[A-Z]{3}")

    /**
     * Leaves out rates that make no sense: zero, negative, or so large or small that nobody
     * could calculate with them. Fails with an IllegalArgumentException when the text is
     * anything but a list of rates.
     */
    fun parse(text: String): Map<String, BigDecimal> {
        requireShallow(text)
        val answer = Json.parseToJsonElement(text).jsonObject
        require(answer["result"]?.jsonPrimitive?.content == "success") { "The rates service reported an error" }
        val rates = requireNotNull(answer["rates"]) { "The answer has no rates" }.jsonObject
            .mapNotNull { (code, value) ->
                // Read as text: a Double would add digits of its own
                val rate = rateOrNull(value.jsonPrimitive.content)
                if (CODE.matches(code) && rate != null && rate.signum() > 0) code to rate else null
            }.toMap()
        require(rates.isNotEmpty()) { "The answer has no usable rates" }
        return rates
    }

    private fun rateOrNull(text: String): BigDecimal? = try {
        parseOutsideNumber(text)
    } catch (e: IllegalArgumentException) {
        null
    }
}
