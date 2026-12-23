package com.youssefsolh.personalwallet.domain.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

/** Reads the answer of ExchangeRate-API's open access endpoint. */
object ExchangeRateFormat {
    private val CODE = Regex("[A-Z]{3}")

    /** Fails with an IllegalArgumentException when the text is anything but a list of rates. */
    fun parse(text: String): Map<String, BigDecimal> {
        val answer = Json.parseToJsonElement(text).jsonObject
        require(answer["result"]?.jsonPrimitive?.content == "success") { "The rates service reported an error" }
        val rates = requireNotNull(answer["rates"]) { "The answer has no rates" }.jsonObject
            .mapNotNull { (code, value) ->
                // Read as text: a Double would add digits of its own
                val rate = value.jsonPrimitive.content.toBigDecimalOrNull()
                if (CODE.matches(code) && rate != null && rate.signum() > 0) code to rate else null
            }.toMap()
        require(rates.isNotEmpty()) { "The answer has no usable rates" }
        return rates
    }
}
