package com.youssefsolh.personalwallet.presentation.ui.common

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ErrorMessagesTest {

    @Test
    fun `a known problem gets its own sentence`() {
        val error = DomainException(DomainError.DEBT_SETTLED_CANNOT_DELETE)
        assertThat(error.toUiText(R.string.transaction_delete_failed))
            .isEqualTo(UiText.Resource(R.string.error_debt_settled_delete))
    }

    @Test
    fun `a known problem is found when it was wrapped on the way up`() {
        val wrapped = RuntimeException("outer", IllegalStateException("middle", DomainException(DomainError.WALLET_NOT_FOUND)))
        assertThat(wrapped.toUiText()).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `every known problem has a different sentence`() {
        val messages = DomainError.entries.map { it.messageRes() }
        assertThat(messages).containsNoDuplicates()
    }

    @Test
    fun `a failed connection says so`() {
        val failures = listOf(
            UnknownHostException("www.googleapis.com"),
            ConnectException("Connection refused"),
            SocketTimeoutException("timeout"),
            SSLHandshakeException("handshake failed"),
            RuntimeException("wrapped", UnknownHostException("www.googleapis.com"))
        )
        for (failure in failures) {
            assertThat(failure.toUiText(R.string.wallet_save_failed)).isEqualTo(UiText.Resource(R.string.error_network))
        }
    }

    @Test
    fun `a file that cannot be written is not blamed on the connection`() {
        assertThat(IOException("No space left on device").toUiText(R.string.export_failed))
            .isEqualTo(UiText.Resource(R.string.export_failed))
        assertThat(FileNotFoundException("exports/x.csv").toUiText(R.string.export_failed))
            .isEqualTo(UiText.Resource(R.string.export_failed))
    }

    @Test
    fun `anything else gets the caller's message, never the exception's own text`() {
        val message = IllegalStateException("SQLITE_BUSY: database is locked").toUiText(R.string.wallet_save_failed)
        assertThat(message).isEqualTo(UiText.Resource(R.string.wallet_save_failed))
    }

    @Test
    fun `without a caller's message there is a general one`() {
        assertThat(IllegalStateException("boom").toUiText()).isEqualTo(UiText.Resource(R.string.error_generic))
    }

    @Test
    fun `each reason an amount is refused has its own sentence`() {
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.REQUIRED).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_required))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.INVALID).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_invalid))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.TOO_MANY_DECIMALS).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_decimals, listOf(2)))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.NOT_POSITIVE).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_not_positive))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.TOO_LARGE).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_digits, listOf(15)))
    }
}
