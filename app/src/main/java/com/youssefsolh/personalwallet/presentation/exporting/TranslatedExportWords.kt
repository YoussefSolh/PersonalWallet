package com.youssefsolh.personalwallet.presentation.exporting

import android.content.Context
import android.icu.text.Collator
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportSummary
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.ExportWord
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale
import javax.inject.Inject

/** The words of the tables, from the texts of the app in the language it has at the moment. */
class TranslatedExportWords @Inject constructor(@ApplicationContext context: Context) : ExportWords {

    // Outside an activity the language chosen in the app has to be asked for
    private val localized = ContextCompat.getContextForLanguage(context)
    private val locale: Locale = localized.resources.configuration.locales[0]

    // The same few words stand in every row
    private val words = EnumMap(ExportWord.entries.associateWith { text(it.textRes()) })

    override fun of(table: ExportTable): String = text(table.nameRes())
    override fun of(column: ExportColumn): String = text(column.nameRes())
    override fun of(word: ExportWord): String = words.getValue(word)

    override fun ofCategory(id: String, storedName: String?): String =
        builtInCategoryNameRes(id)?.let(::text) ?: storedName.orEmpty()

    override val nameOrder: Comparator<String> by lazy {
        val collator = Collator.getInstance(locale)
        Comparator { a, b -> collator.compare(a, b) }
    }

    override val photoFolder: String get() = text(R.string.photos_title)
    override val explanationName: String get() = text(R.string.export_readme_name)

    override fun explanation(summary: ExportSummary): String = buildString {
        fun line(@StringRes id: Int, vararg names: String) = appendLine(text(id, *names))
        line(R.string.export_readme_title, text(R.string.app_name))
        line(R.string.export_readme_made, day(summary.time))
        val period = summary.choice.period
        if (period == null) line(R.string.export_readme_all) else line(R.string.export_readme_period, day(period.start), day(period.end))
        if (summary.wallets.isNotEmpty()) line(R.string.export_readme_wallets, formatList(summary.wallets, locale))
        appendLine()
        line(R.string.export_readme_open, summary.style.separator.toString(), summary.style.decimalSign.toString())

        for ((table, rows) in summary.rows) {
            appendLine()
            // How many lines each table has shows whether something is missing
            appendLine("${of(table)}.csv: $rows")
            when (table) {
                ExportTable.TRANSACTIONS -> {
                    line(R.string.export_readme_transactions)
                    line(R.string.export_readme_transfers)
                    line(R.string.export_readme_parts, of(ExportColumn.ID))
                    line(R.string.export_readme_kinds, of(ExportWord.ADJUSTMENT), of(ExportWord.DEBT))
                    line(R.string.export_readme_worth, of(ExportColumn.AMOUNT_IN_DEFAULT))
                    line(R.string.export_readme_import, text(R.string.settings_import))
                }
                ExportTable.WALLETS -> line(R.string.export_readme_sum, of(ExportColumn.AMOUNT), of(ExportColumn.OTHER_AMOUNT))
                ExportTable.CURRENCIES -> line(R.string.export_readme_rates)
                else -> Unit
            }
        }

        appendLine()
        if (summary.photoCount > 0) line(R.string.export_readme_photos, photoFolder)
        if (summary.missingPhotoCount > 0) line(R.string.export_photos_missing, summary.missingPhotoCount.toString())
        line(R.string.export_readme_safe)
    }

    private fun text(@StringRes id: Int, vararg names: String): String = localized.getString(id, *names)

    /** With Western digits, like the dates in the tables. */
    private fun day(millis: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
}

@StringRes
private fun ExportTable.nameRes(): Int = when (this) {
    ExportTable.TRANSACTIONS -> R.string.wallet_transactions
    ExportTable.WALLETS -> R.string.dashboard_wallets
    ExportTable.GOALS -> R.string.goals_title
    ExportTable.BUDGETS -> R.string.budgets_title
    ExportTable.RECURRING -> R.string.bills_title
    ExportTable.DEBTS -> R.string.debts_title
    ExportTable.DEBT_PAYMENTS -> R.string.export_table_payments
    ExportTable.CIRCLES -> R.string.export_table_circles
    ExportTable.CIRCLE_SHARES -> R.string.export_table_circle_shares
    ExportTable.CIRCLE_PAYMENTS -> R.string.export_table_circle_payments
    ExportTable.LOANS -> R.string.export_table_loans
    ExportTable.LOAN_PAYMENTS -> R.string.export_table_loan_payments
    ExportTable.BELONGINGS -> R.string.export_table_belongings
    ExportTable.BELONGING_VALUES -> R.string.export_table_belonging_values
    ExportTable.CATEGORIES -> R.string.settings_categories
    ExportTable.CURRENCIES -> R.string.settings_currencies
}

@StringRes
private fun ExportColumn.nameRes(): Int = when (this) {
    ExportColumn.DATE -> R.string.export_column_date
    ExportColumn.TIME -> R.string.export_column_time
    ExportColumn.TYPE -> R.string.export_column_type
    ExportColumn.WALLET -> R.string.export_column_wallet
    ExportColumn.AMOUNT -> R.string.export_column_amount
    ExportColumn.CURRENCY -> R.string.export_column_currency
    ExportColumn.CATEGORY -> R.string.export_column_category
    ExportColumn.SUBCATEGORY -> R.string.export_column_subcategory
    ExportColumn.DESCRIPTION -> R.string.export_column_description
    ExportColumn.OTHER_WALLET -> R.string.export_column_other_wallet
    ExportColumn.OTHER_AMOUNT -> R.string.export_column_other_amount
    ExportColumn.OTHER_CURRENCY -> R.string.export_column_other_currency
    ExportColumn.AMOUNT_IN_DEFAULT -> R.string.export_column_in_default
    ExportColumn.DEFAULT_CURRENCY, ExportColumn.IS_DEFAULT -> R.string.export_column_default_currency
    ExportColumn.TAGS -> R.string.export_column_tags
    ExportColumn.DEBIT_CARD -> R.string.export_column_debit_card
    ExportColumn.PART_NOTE -> R.string.export_column_part_note
    ExportColumn.PHOTOS -> R.string.photos_title
    ExportColumn.ID -> R.string.export_column_id
    ExportColumn.GOAL -> R.string.export_column_goal
    ExportColumn.STARTING_BALANCE -> R.string.wallet_starting_balance_label
    ExportColumn.BALANCE_BEFORE -> R.string.export_column_balance_start
    ExportColumn.BALANCE_AFTER -> R.string.export_column_balance_end
    ExportColumn.CURRENT_BALANCE -> R.string.wallet_current_balance_label
    ExportColumn.IS_IN_TOTAL -> R.string.export_column_in_total
    ExportColumn.ACCOUNT_TYPE -> R.string.export_column_account_type
    ExportColumn.IS_EVERYDAY -> R.string.export_column_everyday
    ExportColumn.LOW_BALANCE -> R.string.export_column_low_balance
    ExportColumn.INTEREST_RATE -> R.string.export_column_interest_rate
    ExportColumn.CREDIT_LIMIT -> R.string.export_column_credit_limit
    ExportColumn.STATEMENT_DAY -> R.string.export_column_statement_day
    ExportColumn.CARD_DUE_DAY -> R.string.export_column_card_due_day
    ExportColumn.TARGET -> R.string.goal_target_label
    ExportColumn.TARGET_DATE -> R.string.export_column_by_when
    ExportColumn.IS_FINISHED -> R.string.goal_finished
    ExportColumn.LIMIT -> R.string.export_column_limit
    ExportColumn.PERIOD -> R.string.budget_period_title
    ExportColumn.COUNTED_FROM -> R.string.budget_start_label
    ExportColumn.CARRIES_OVER -> R.string.budget_carry_title
    ExportColumn.REPEATS -> R.string.recurring_frequency_label
    ExportColumn.FIRST_DATE -> R.string.recurring_first_label
    ExportColumn.NEXT_DATE -> R.string.recurring_next_label
    ExportColumn.LAST_DAY -> R.string.export_column_last_day
    ExportColumn.ASKS_FIRST -> R.string.bill_asks_first
    ExportColumn.IS_PAUSED -> R.string.recurring_paused
    ExportColumn.PRICE_IN_ALL -> R.string.export_column_price
    ExportColumn.PERSON -> R.string.debt_person_label
    ExportColumn.PAID_BACK -> R.string.export_column_paid_back
    ExportColumn.SET_OFF -> R.string.export_column_set_off
    ExportColumn.STILL_OPEN -> R.string.export_column_still_open
    ExportColumn.DUE_DATE -> R.string.export_column_due_date
    ExportColumn.SHARED_TOTAL -> R.string.export_column_paid_for_all
    ExportColumn.CHECKED_UNTIL -> R.string.export_column_checked_until
    ExportColumn.IS_SUBSCRIPTION -> R.string.export_column_subscription
    ExportColumn.TRIAL_UNTIL -> R.string.export_column_trial_until
    ExportColumn.PREVIOUS_PRICE -> R.string.export_column_previous_price
    ExportColumn.PRICE_SINCE -> R.string.export_column_price_since
    ExportColumn.CIRCLE -> R.string.export_column_circle
    ExportColumn.CONTRIBUTION -> R.string.export_column_contribution
    ExportColumn.ROUNDS -> R.string.export_column_rounds
    ExportColumn.PAID_IN -> R.string.export_column_paid_in
    ExportColumn.RECEIVED -> R.string.export_column_received
    ExportColumn.IS_ME -> R.string.export_column_is_me
    ExportColumn.PLACE -> R.string.export_column_place
    ExportColumn.IS_HALF -> R.string.export_column_half
    ExportColumn.ROUND -> R.string.export_column_round
    ExportColumn.LOAN -> R.string.export_column_loan
    ExportColumn.LENDER -> R.string.export_column_lender
    ExportColumn.BORROWED -> R.string.export_column_borrowed
    ExportColumn.OWED_AT_START -> R.string.export_column_owed_at_start
    ExportColumn.PAYMENT -> R.string.export_column_payment
    ExportColumn.NUMBER_OF_PAYMENTS -> R.string.export_column_payment_count
    ExportColumn.FIRST_PAYMENT -> R.string.export_column_first_payment
    ExportColumn.PRINCIPAL -> R.string.export_column_principal
    ExportColumn.INTEREST -> R.string.export_column_interest
    ExportColumn.PAID_EXTRA -> R.string.export_column_extra
    ExportColumn.IS_CORRECTION -> R.string.export_column_correction
    ExportColumn.BELONGING -> R.string.export_column_belonging
    ExportColumn.QUANTITY -> R.string.export_column_quantity
    ExportColumn.UNIT -> R.string.export_column_unit
    ExportColumn.VALUE -> R.string.export_column_value
    ExportColumn.ICON -> R.string.category_icon_label
    ExportColumn.COLOR -> R.string.category_color_label
    ExportColumn.CODE -> R.string.currency_code_label
    ExportColumn.NAME -> R.string.currency_name_label
    ExportColumn.SYMBOL -> R.string.currency_symbol_label
    ExportColumn.DECIMALS -> R.string.currency_decimals_label
    ExportColumn.RATE -> R.string.export_column_rate
    ExportColumn.RATE_DATE -> R.string.export_column_rate_date
    ExportColumn.SECOND_RATE -> R.string.second_rate
    ExportColumn.USES_SECOND_RATE -> R.string.export_column_uses_second_rate
}

@StringRes
private fun ExportWord.textRes(): Int = when (this) {
    ExportWord.YES -> R.string.export_yes
    ExportWord.NO -> R.string.export_no
    ExportWord.INCOME -> R.string.type_income
    ExportWord.EXPENSE -> R.string.type_expense
    ExportWord.TRANSFER -> R.string.type_transfer
    ExportWord.ADJUSTMENT -> R.string.category_adjustment
    ExportWord.DEBT, ExportWord.OPEN_TRANSFER_DEBT -> R.string.transaction_debt_open
    ExportWord.SETTLED_TRANSFER_DEBT -> R.string.transaction_debt_settled
    ExportWord.TRANSFER_FEE -> R.string.fee_title
    ExportWord.DELETED_WALLET -> R.string.wallet_deleted_name
    ExportWord.CASH -> R.string.account_cash
    ExportWord.BANK_ACCOUNT -> R.string.account_bank
    ExportWord.SAVINGS_ACCOUNT -> R.string.account_savings
    ExportWord.CREDIT_CARD -> R.string.card_title
    ExportWord.PREPAID_CARD -> R.string.account_prepaid
    ExportWord.E_WALLET -> R.string.account_e_wallet
    ExportWord.OTHER_ACCOUNT -> R.string.account_other
    ExportWord.ALL_SPENDING -> R.string.budget_all_spending
    ExportWord.MONTH -> R.string.budget_period_month
    ExportWord.WEEK -> R.string.budget_period_week
    ExportWord.TWO_WEEKS -> R.string.budget_period_two_weeks
    ExportWord.EVERY_DAY -> R.string.frequency_daily
    ExportWord.EVERY_WEEK -> R.string.frequency_weekly
    ExportWord.EVERY_TWO_WEEKS -> R.string.frequency_two_weeks
    ExportWord.EVERY_MONTH -> R.string.frequency_monthly
    ExportWord.EVERY_YEAR -> R.string.frequency_yearly
    ExportWord.I_LENT -> R.string.debt_direction_lent
    ExportWord.I_BORROWED -> R.string.debt_direction_borrowed
    ExportWord.PAID_INTO_CIRCLE -> R.string.category_circle_paid_in
    ExportWord.POT_OF_CIRCLE -> R.string.category_circle_pot
    ExportWord.EQUAL_PAYMENTS -> R.string.export_loan_equal_payments
    ExportWord.EQUAL_PRINCIPAL -> R.string.export_loan_equal_principal
    ExportWord.NO_INTEREST -> R.string.export_loan_no_interest
    ExportWord.GOLD -> R.string.export_belonging_gold
    ExportWord.CAR -> R.string.export_belonging_car
    ExportWord.PROPERTY -> R.string.export_belonging_property
    ExportWord.INVESTMENT -> R.string.export_belonging_investment
    ExportWord.OTHER_BELONGING -> R.string.account_other
}
