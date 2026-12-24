package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.StringRes
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAuthIOException
import com.google.api.client.http.HttpResponseException
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

@StringRes
fun DomainError.messageRes(): Int = when (this) {
    DomainError.WALLET_NOT_FOUND -> R.string.error_wallet_not_found
    DomainError.TRANSACTION_NOT_FOUND -> R.string.error_transaction_not_found
    DomainError.CATEGORY_NOT_FOUND -> R.string.error_category_not_found
    DomainError.CURRENCY_NOT_FOUND -> R.string.error_currency_not_found
    DomainError.CURRENCY_ALREADY_EXISTS -> R.string.error_currency_exists
    DomainError.WALLET_CURRENCY_LOCKED -> R.string.error_wallet_currency_locked
    DomainError.DEBT_SETTLED_CANNOT_DELETE -> R.string.error_debt_settled_delete
    DomainError.DEBT_SETTLED_CANNOT_EDIT -> R.string.error_debt_settled_edit
    DomainError.SETTLEMENT_CANNOT_EDIT -> R.string.error_settlement_edit
    DomainError.CURRENCY_IN_USE -> R.string.error_currency_in_use
    DomainError.CURRENCY_CANNOT_BE_DELETED -> R.string.error_currency_not_deletable
    DomainError.CURRENCY_HAS_NO_RATE -> R.string.error_currency_no_rate
    DomainError.NOT_SIGNED_IN -> R.string.error_not_signed_in
    DomainError.GOOGLE_ACCOUNT_REQUIRED -> R.string.error_google_account_required
    DomainError.SIGN_IN_INCOMPLETE -> R.string.error_sign_in_incomplete
    DomainError.NO_INTERNET -> R.string.error_network
    DomainError.DRIVE_NOT_CONNECTED -> R.string.error_drive_not_connected
    DomainError.DRIVE_PERMISSION_NEEDED -> R.string.error_drive_permission
    DomainError.DRIVE_FULL -> R.string.error_drive_full
    DomainError.DRIVE_NO_ANSWER -> R.string.error_drive
    DomainError.DRIVE_NOT_SET_UP -> R.string.error_drive_not_set_up
    DomainError.NO_GOOGLE_SERVICES -> R.string.error_no_google_services
    DomainError.BACKUP_GONE -> R.string.error_backup_gone
    DomainError.BACKUP_FROM_NEWER_VERSION -> R.string.error_backup_newer_version
    DomainError.NOT_A_BACKUP_FILE -> R.string.error_not_a_backup_file
    DomainError.NOTHING_TO_UNDO -> R.string.error_nothing_to_undo
    DomainError.UNDO_NOT_POSSIBLE -> R.string.error_undo_not_possible
    DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE -> R.string.error_no_online_rate
    DomainError.DEBT_NOT_FOUND -> R.string.error_debt_not_found
    DomainError.DEBT_NOT_OPEN -> R.string.error_debt_not_open
    DomainError.PAYMENT_TOO_LARGE -> R.string.error_payment_too_large
    DomainError.WALLET_CURRENCY_DIFFERS -> R.string.error_wallet_currency_differs
    DomainError.TRANSACTION_BELONGS_TO_DEBT -> R.string.error_transaction_belongs_to_debt
}

/**
 * The one place a failure becomes text for the user. Exception messages are never
 * shown: a known [DomainError] gets its own sentence, Google Drive and connection
 * problems get theirs, and anything else gets [fallback], which should say what the
 * user was trying to do ("Couldn't save the transaction").
 */
fun Throwable.toUiText(@StringRes fallback: Int = R.string.error_generic): UiText {
    // Failures are often wrapped on the way up, so look at the causes too
    val chain = generateSequence(this) { it.cause }.take(8).toList()

    chain.filterIsInstance<DomainException>().firstOrNull()?.let {
        return UiText.Resource(it.error.messageRes())
    }
    for (error in chain) {
        when (error) {
            is GoogleAuthIOException -> return UiText.Resource(R.string.error_drive_permission)
            is HttpResponseException -> return UiText.Resource(
                if (error.statusCode == 401 || error.statusCode == 403) {
                    R.string.error_drive_permission
                } else {
                    R.string.error_drive
                }
            )
        }
    }
    if (chain.any { it.isConnectionProblem() }) return UiText.Resource(R.string.error_network)
    return UiText.Resource(fallback)
}

/**
 * The connection itself failed. Other I/O errors (a file that cannot be written, a full
 * disk) are not the network's fault and get the caller's own message.
 */
private fun Throwable.isConnectionProblem(): Boolean =
    this is UnknownHostException || this is SocketException ||
        this is SocketTimeoutException || this is SSLException

fun MoneyParser.Reason.message(): UiText = when (this) {
    MoneyParser.Reason.REQUIRED -> uiText(R.string.error_amount_required)
    MoneyParser.Reason.INVALID -> uiText(R.string.error_amount_invalid)
    MoneyParser.Reason.TOO_MANY_DECIMALS -> uiText(R.string.error_amount_decimals, MAX_DECIMALS)
    MoneyParser.Reason.AMBIGUOUS_SEPARATOR -> uiText(R.string.error_amount_ambiguous, EXAMPLE_THOUSANDS)
    MoneyParser.Reason.NOT_POSITIVE -> uiText(R.string.error_amount_not_positive)
}

// Numbers are filled in, so that they are written in the digits of the language
private const val MAX_DECIMALS = 2
private const val EXAMPLE_THOUSANDS = 1500

fun MoneyParser.Result.Error.toUiText(): UiText = reason.message()
