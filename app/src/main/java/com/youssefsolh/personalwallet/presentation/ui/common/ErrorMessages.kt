package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.photos.isStorageFull
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

@StringRes
fun DomainError.messageRes(): Int = when (this) {
    DomainError.WALLET_NOT_FOUND -> R.string.error_wallet_not_found
    DomainError.DEBIT_CARD_NOT_FOUND -> R.string.error_debit_card_not_found
    DomainError.TRANSACTION_NOT_FOUND -> R.string.error_transaction_not_found
    DomainError.CATEGORY_NOT_FOUND -> R.string.error_category_not_found
    DomainError.CATEGORY_PARENT_NOT_POSSIBLE -> R.string.error_category_parent
    DomainError.PHOTO_UNREADABLE -> R.string.error_photo_unreadable
    DomainError.PHOTO_DAMAGED -> R.string.error_photo_damaged
    DomainError.TOO_MANY_PHOTOS -> R.string.error_too_many_photos
    DomainError.STORAGE_FULL -> R.string.error_storage_full
    DomainError.CURRENCY_NOT_FOUND -> R.string.error_currency_not_found
    DomainError.CURRENCY_ALREADY_EXISTS -> R.string.error_currency_exists
    DomainError.WALLET_CURRENCY_LOCKED -> R.string.error_wallet_currency_locked
    DomainError.DEBT_SETTLED_CANNOT_DELETE -> R.string.error_debt_settled_delete
    DomainError.DEBT_SETTLED_CANNOT_EDIT -> R.string.error_debt_settled_edit
    DomainError.SETTLEMENT_CANNOT_EDIT -> R.string.error_settlement_edit
    DomainError.CURRENCY_IN_USE -> R.string.error_currency_in_use
    DomainError.CURRENCY_CANNOT_BE_DELETED -> R.string.error_currency_not_deletable
    DomainError.CURRENCY_HAS_NO_RATE -> R.string.error_currency_no_rate
    DomainError.NO_RATE_FOR_TRANSFER -> R.string.error_transfer_no_rate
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
    DomainError.CURRENCY_HAS_NO_ONLINE_RATE -> R.string.error_currency_no_online_rate
    DomainError.DEBT_NOT_FOUND -> R.string.error_debt_not_found
    DomainError.DEBT_NOT_OPEN -> R.string.error_debt_not_open
    DomainError.CIRCLE_NOT_FOUND -> R.string.error_circle_not_found
    DomainError.PAYMENT_TOO_LARGE -> R.string.error_payment_too_large
    DomainError.WALLET_CURRENCY_DIFFERS -> R.string.error_wallet_currency_differs
    DomainError.EXPENSE_IS_SHARED -> R.string.error_expense_is_shared
    DomainError.SHARED_PART_PAID_BACK -> R.string.error_shared_part_paid_back
    DomainError.TRANSACTION_BELONGS_TO_DEBT -> R.string.error_transaction_belongs_to_debt
    DomainError.TRANSACTION_BELONGS_TO_CIRCLE -> R.string.error_transaction_belongs_to_circle
    DomainError.TRANSACTION_BELONGS_TO_LOAN -> R.string.error_transaction_belongs_to_loan
    DomainError.AMOUNT_TOO_LARGE -> R.string.error_amount_too_large
    DomainError.RATES_OUT_OF_RANGE -> R.string.error_rates_out_of_range
    DomainError.BACKUP_TOO_LARGE -> R.string.error_backup_too_large
    DomainError.BACKUP_DIFFERS -> R.string.error_backup_differs
    DomainError.BACKUP_NOT_KEPT -> R.string.error_backup_not_kept
    DomainError.BACKUPS_ON_HOLD -> R.string.backup_auto_held
    DomainError.BACKUPS_FAILED -> R.string.backup_auto_failed
    DomainError.BACKUPS_NOT_RUN -> R.string.error_backups_not_run
    DomainError.BACKUPS_WITHOUT_WIFI -> R.string.error_backups_without_wifi
    DomainError.FOLDER_GONE -> R.string.error_folder_gone
    DomainError.FOLDER_NOT_ALLOWED -> R.string.error_folder_not_allowed
    DomainError.FOLDER_FULL -> R.string.error_folder_full
    DomainError.FOLDER_NO_ANSWER -> R.string.error_folder_no_answer
    DomainError.FOLDER_NOT_USABLE -> R.string.error_folder_not_usable
    DomainError.GOAL_NOT_FOUND -> R.string.error_goal_not_found
    DomainError.GOAL_HOLDS_MONEY -> R.string.error_goal_holds_money
    DomainError.GOAL_TAKES_ONLY_TRANSFERS -> R.string.error_goal_only_transfers
    DomainError.MORE_THAN_IN_GOAL -> R.string.error_goal_more_than_in_it
    DomainError.PASSWORD_NEEDED -> R.string.error_backup_password_needed
    DomainError.WRONG_PASSWORD -> R.string.error_backup_wrong_password
    DomainError.BACKUP_DAMAGED -> R.string.error_backup_damaged
    DomainError.BACKUP_LOCK_NEEDS_PASSWORD -> R.string.error_backup_lock_needs_password
}

/**
 * The one place a failure becomes text for the user. Exception messages are never
 * shown: a known [DomainError] gets its own sentence, connection problems and a full phone
 * get theirs, and anything else gets [fallback], which should say what the user was trying to do
 * ("Couldn't save the transaction").
 */
fun Throwable.toUiText(@StringRes fallback: Int = R.string.error_generic): UiText {
    val chain = causes()

    chain.filterIsInstance<DomainException>().firstOrNull()?.let {
        return UiText.Resource(it.error.messageRes())
    }
    if (isConnectionProblem()) return UiText.Resource(R.string.error_network)
    // Whatever could not be saved: only making room helps, and trying again does not
    if (isStorageFull()) return UiText.Resource(R.string.error_storage_full)
    return UiText.Resource(fallback)
}

/** Failures are often wrapped on the way up, so what counts may be further down. */
private fun Throwable.causes(): List<Throwable> = generateSequence(this) { it.cause }.take(8).toList()

/**
 * The connection itself failed. Other I/O errors, such as a file that cannot be written,
 * are not the network's fault.
 */
fun Throwable.isConnectionProblem(): Boolean = causes().any {
    it is UnknownHostException || it is SocketException || it is SocketTimeoutException || it is SSLException
}

/**
 * What is wrong with an amount in a currency with [decimals] decimals, and what a right one looks
 * like, with the digits and separators the user knows.
 */
fun MoneyParser.Result.Error.toUiText(decimals: Int = CurrencyDecimals.DEFAULT): UiText = when (reason) {
    MoneyParser.Reason.REQUIRED -> uiText(R.string.error_amount_required)
    MoneyParser.Reason.INVALID -> uiText(R.string.error_amount_not_a_number, exampleAmount(decimals))
    MoneyParser.Reason.TOO_MANY_DECIMALS -> uiText(
        if (decimals == 0) R.string.error_amount_whole_only else R.string.error_amount_too_many_decimals,
        exampleAmount(decimals)
    )
    MoneyParser.Reason.AMBIGUOUS_SEPARATOR -> uiText(R.string.error_amount_unclear, exampleAmount(decimals))
    MoneyParser.Reason.NOT_POSITIVE -> uiText(R.string.error_amount_not_positive)
    MoneyParser.Reason.TOO_LARGE -> uiText(R.string.error_amount_digits, Limits.TYPED_DIGITS)
}

/** "1,250.50" in a currency with two decimals. */
private fun exampleAmount(decimals: Int): String =
    formatOpenly(BigDecimal("1250.5").setScale(decimals, RoundingMode.DOWN), MoneyUnit(symbol = "", decimals))
