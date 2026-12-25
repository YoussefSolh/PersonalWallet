package com.youssefsolh.personalwallet.data.remote.rates

import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.util.readTextUpTo
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.util.ExchangeRateFormat
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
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
class OpenExchangeRateSource(
    private val endpoint: String,
    /** For the whole answer, from the first byte sent to the last one read. */
    private val timeLimitMillis: Long
) : ExchangeRateSource {

    @Inject constructor() : this(ENDPOINT, TIME_LIMIT_MILLIS)

    /** A read from the network cannot be interrupted, so it runs apart from whoever waits for it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun latestRates(): Result<Map<String, BigDecimal>> = withContext(Dispatchers.IO) {
        resultOf {
            val connection = URL(endpoint).openConnection() as HttpURLConnection
            val rates = scope.async {
                ExchangeRateFormat.parse(download(connection, beforeEachPiece = { ensureActive() }))
            }
            try {
                withTimeout(timeLimitMillis) { rates.await() }
            } catch (e: TimeoutCancellationException) {
                throw SocketTimeoutException("The rates service took too long")
            } finally {
                rates.cancel()
                // Closes the connection under a read that is still waiting
                scope.launch { resultOf { connection.disconnect() } }
            }
        }
    }

    private fun download(connection: HttpURLConnection, beforeEachPiece: () -> Unit): String {
        // The privacy policy names one service, so nothing it answers may send the app on to another
        connection.instanceFollowRedirects = false
        // Instead of the phone's model and Android version, which are sent by default
        connection.setRequestProperty("User-Agent", BuildConfig.PLAIN_NAME)
        connection.connectTimeout = PIECE_TIMEOUT_MILLIS
        connection.readTimeout = PIECE_TIMEOUT_MILLIS
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            throw IOException("The rates service answered ${connection.responseCode}")
        }
        return connection.inputStream.use { it.readTextUpTo(MAX_BYTES, beforeEachPiece) }
            ?: throw IOException("The answer of the rates service is too long")
    }

    companion object {
        private const val ENDPOINT = "https://open.er-api.com/v6/latest/USD"
        private const val TIME_LIMIT_MILLIS = 30_000L

        /** Each time nothing arrives at all. */
        private const val PIECE_TIMEOUT_MILLIS = 15_000

        /** The real answer has less than a tenth of this. */
        private const val MAX_BYTES = 256 * 1024

        /** For the credit the service asks for. */
        const val WEBSITE = "https://www.exchangerate-api.com"
    }
}
