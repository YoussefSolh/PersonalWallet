package com.youssefsolh.personalwallet.data.remote.rates

import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.util.ExchangeRateFormat
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ExchangeRate-API's open access endpoint: no key, new rates once a day, and a credit with
 * a link wherever the rates are used (https://www.exchangerate-api.com/docs/free).
 *
 * The request is the same for everyone. It does not say which currencies the user has.
 */
@Singleton
class OpenExchangeRateSource @Inject constructor() : ExchangeRateSource {

    override suspend fun latestRates(): Result<Map<String, BigDecimal>> = withContext(Dispatchers.IO) {
        resultOf {
            val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
            try {
                // Instead of the phone's model and Android version, which are sent by default
                connection.setRequestProperty("User-Agent", "PersonalWallet")
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("The rates service answered ${connection.responseCode}")
                }
                ExchangeRateFormat.parse(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        private const val ENDPOINT = "https://open.er-api.com/v6/latest/USD"
        private const val TIMEOUT_MILLIS = 15_000

        /** For the credit the service asks for. */
        const val WEBSITE = "https://www.exchangerate-api.com"
    }
}
