package com.youssefsolh.personalwallet.presentation.importing

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.ImportLimits
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.importing.RowKinds
import com.youssefsolh.personalwallet.domain.importing.RowProblem
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

internal fun ImportFailure.message(): UiText = when (this) {
    ImportFailure.EMPTY -> uiText(R.string.import_error_empty)
    ImportFailure.TOO_LARGE -> uiText(R.string.import_error_too_large, ImportLimits.MAX_BYTES / (1024 * 1024))
    ImportFailure.TOO_MANY_ROWS -> uiText(R.string.import_error_too_many_rows, formatCount(ImportLimits.MAX_ROWS))
    ImportFailure.SPREADSHEET -> uiText(R.string.import_error_spreadsheet)
    ImportFailure.PDF -> uiText(R.string.import_error_pdf)
    ImportFailure.OWN_BACKUP -> uiText(R.string.import_error_own_backup)
    ImportFailure.NOT_A_TABLE -> uiText(R.string.import_error_no_table)
    ImportFailure.TOO_MANY_WALLETS -> uiText(R.string.import_error_wallets, ImportLimits.MAX_NEW_WALLETS)
    ImportFailure.TOO_MANY_CATEGORIES -> uiText(R.string.import_error_categories, formatCount(ImportLimits.MAX_NEW_CATEGORIES))
    ImportFailure.CHOICE_OUTDATED -> uiText(R.string.import_error_outdated)
    ImportFailure.UNDO_NOT_POSSIBLE -> uiText(R.string.import_error_undo)
}

internal fun Throwable.toImportText(@StringRes fallback: Int): UiText =
    generateSequence(this) { it.cause }.take(8).filterIsInstance<ImportException>().firstOrNull()?.failure?.message() ?: toUiText(fallback)

@StringRes
internal fun RowProblem.textRes(): Int = when (this) {
    RowProblem.NO_DATE -> R.string.import_problem_no_date
    RowProblem.BAD_DATE -> R.string.import_problem_bad_date
    RowProblem.NO_AMOUNT -> R.string.import_problem_no_amount
    RowProblem.BAD_AMOUNT -> R.string.import_problem_bad_amount
    RowProblem.ZERO_AMOUNT -> R.string.import_problem_zero
    RowProblem.AMOUNT_TOO_LARGE -> R.string.import_problem_too_large
    RowProblem.UNKNOWN_TYPE -> R.string.import_problem_type
    RowProblem.UNKNOWN_CURRENCY -> R.string.import_problem_currency
    RowProblem.SAME_WALLET -> R.string.import_problem_same_wallet
    RowProblem.CANCELLED -> R.string.import_problem_cancelled
    RowProblem.DECLINED -> R.string.import_problem_declined
    RowProblem.PLANNED -> R.string.import_problem_planned
}

/** The fields the user chooses columns for. The others only exist in files of apps that are known. */
@StringRes
internal fun ImportField.labelRes(): Int = when (this) {
    ImportField.DATE -> R.string.transaction_date_label
    ImportField.AMOUNT -> R.string.transaction_amount_label
    ImportField.MONEY_IN -> R.string.import_field_money_in
    ImportField.MONEY_OUT -> R.string.import_field_money_out
    ImportField.TYPE -> R.string.import_field_type
    ImportField.CATEGORY -> R.string.transaction_category_label
    ImportField.SUBCATEGORY -> R.string.import_field_subcategory
    ImportField.WALLET -> R.string.wallet_title_fallback
    ImportField.OTHER_WALLET -> R.string.import_field_other_wallet
    ImportField.DESCRIPTION -> R.string.transaction_description_label
    ImportField.MORE_DESCRIPTION -> R.string.import_field_more_description
    ImportField.CURRENCY -> R.string.wallet_currency_label
    ImportField.TIME -> R.string.import_field_time
    ImportField.TAGS -> R.string.tags_title
    ImportField.BALANCE -> R.string.import_field_balance
    ImportField.FEE -> R.string.fee_label
    else -> R.string.transaction_description_label
}

@StringRes
internal fun Alphabet.labelRes(): Int = when (this) {
    Alphabet.LATIN -> R.string.import_letters_latin
    Alphabet.ARABIC -> R.string.import_letters_arabic
    Alphabet.CYRILLIC -> R.string.import_letters_cyrillic
    Alphabet.CHINESE -> R.string.import_letters_chinese
}

/** What a word in the type column can mean. That "Transfer" is one says nothing about which way the money went. */
internal fun meaningsOf(word: String): List<RowKind> =
    listOf(RowKind.INCOME, RowKind.EXPENSE, RowKind.TRANSFER, RowKind.LEFT_OUT).filter { it != RowKind.TRANSFER || RowKinds.of(word) != RowKind.TRANSFER }

@StringRes
internal fun RowKind.labelRes(): Int = when (this) {
    RowKind.INCOME -> R.string.type_income
    RowKind.EXPENSE -> R.string.type_expense
    RowKind.TRANSFER, RowKind.TRANSFER_OUT, RowKind.TRANSFER_IN -> R.string.type_transfer
    RowKind.BALANCE -> R.string.category_adjustment
    RowKind.LEFT_OUT -> R.string.import_leave_out
}

/** The name of the app. Without a name of its own it is this one. */
@Composable
internal fun SourceApp.name(): String = title ?: stringResource(R.string.app_name)

@Composable
internal fun transactionCount(count: Int): String = pluralStringResource(R.plurals.import_transactions, count, formatCount(count))

/** How amounts in a currency are written, also when the app does not have that currency yet. */
internal fun List<Currency>.unitOf(code: String): MoneyUnit = firstOrNull { it.code == code }?.unit ?: MoneyUnit.ofCode(code)
