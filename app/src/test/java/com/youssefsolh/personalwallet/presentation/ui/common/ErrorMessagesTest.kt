package com.youssefsolh.personalwallet.presentation.ui.common

import android.database.sqlite.SQLiteFullException
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.testutil.LocaleRule
import org.junit.Rule
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLHandshakeException

class ErrorMessagesTest {

    @get:Rule
    val locale = LocaleRule()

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
        assertThat(IOException("open failed: EACCES (Permission denied)").toUiText(R.string.export_failed))
            .isEqualTo(UiText.Resource(R.string.export_failed))
        assertThat(FileNotFoundException("exports/x.csv").toUiText(R.string.export_failed))
            .isEqualTo(UiText.Resource(R.string.export_failed))
    }

    /** Trying again does not help then, and "Couldn't save" does not say what would. */
    @Test
    fun `a full phone is named, whatever was being saved`() {
        val failures = listOf(
            SQLiteFullException("database or disk is full (code 13 SQLITE_FULL)"),
            IOException("write failed: ENOSPC (No space left on device)"),
            IllegalStateException("The file could not be written", IOException("No space left on device"))
        )
        for (failure in failures) {
            assertThat(failure.toUiText(R.string.wallet_save_failed)).isEqualTo(UiText.Resource(R.string.error_storage_full))
        }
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
            .isEqualTo(UiText.Resource(R.string.error_amount_not_a_number, listOf("1,250.50")))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.TOO_MANY_DECIMALS).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1,250.50")))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.AMBIGUOUS_SEPARATOR).toUiText(decimals = 3))
            .isEqualTo(UiText.Resource(R.string.error_amount_unclear, listOf("1,250.500")))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.NOT_POSITIVE).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_not_positive))
        assertThat(MoneyParser.Result.Error(MoneyParser.Reason.TOO_LARGE).toUiText())
            .isEqualTo(UiText.Resource(R.string.error_amount_digits, listOf(15)))
    }

    @Test
    fun `the example has the decimals of the currency and the separators of the country`() {
        val tooMany = MoneyParser.Result.Error(MoneyParser.Reason.TOO_MANY_DECIMALS)
        assertThat(tooMany.toUiText(decimals = 0)).isEqualTo(UiText.Resource(R.string.error_amount_whole_only, listOf("1,250")))
        assertThat(tooMany.toUiText(decimals = 3))
            .isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1,250.500")))

        Locale.setDefault(Locale.GERMANY)
        assertThat(tooMany.toUiText(decimals = 2))
            .isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1.250,50")))
    }
}
