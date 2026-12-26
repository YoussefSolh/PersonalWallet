package com.youssefsolh.personalwallet.presentation.help

import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R

/**
 * The questions people ask, in the order in which they usually come up. An answer that names a
 * button or a screen gets the name from the app's own texts ([names]), so the two always agree.
 */
enum class HelpTopic(@StringRes val question: Int, @StringRes val answer: Int, @StringRes vararg val names: Int) {
    MISTAKE(R.string.help_mistake_question, R.string.help_mistake_answer, R.string.action_undo),
    SENTENCE(R.string.help_sentence_question, R.string.help_sentence_answer, R.string.sentence_open, R.string.sentence_example, R.string.sentence_fill_in),
    RECEIPT(R.string.help_receipt_question, R.string.help_receipt_answer, R.string.settings_title, R.string.receipt_reading_title),
    SPLIT(R.string.help_split_question, R.string.help_split_answer, R.string.split_action),
    SHARED(R.string.help_shared_question, R.string.help_shared_answer, R.string.share_action, R.string.share_other_paid),
    BALANCE(R.string.help_balance_question, R.string.help_balance_answer, R.string.wallet_menu_edit),
    MATCH(R.string.help_match_question, R.string.help_match_answer, R.string.compare_title, R.string.match_use_file, R.string.action_undo),
    BUDGET(R.string.help_budget_question, R.string.help_budget_answer, R.string.planning_title),
    BILL(R.string.help_bill_question, R.string.help_bill_answer, R.string.planning_title, R.string.recurring_asks_title),
    LEFT(R.string.help_left_question, R.string.help_left_answer, R.string.settings_title, R.string.left_title),
    HELD_MONEY(R.string.help_held_question, R.string.help_held_answer, R.string.everyday_title, R.string.currency_list_add_own),
    CARD(R.string.help_card_question, R.string.help_card_answer, R.string.card_title),
    DEBIT_CARD(R.string.help_debit_card_question, R.string.help_debit_card_answer, R.string.debit_card_add, R.string.debit_card_belongs),
    SAVINGS_ACCOUNT(R.string.help_savings_question, R.string.help_savings_answer, R.string.account_savings),
    INSTALMENTS(R.string.help_instalments_question, R.string.help_instalments_answer, R.string.card_instalments_title),
    LOANS(R.string.help_loans_question, R.string.help_loans_answer, R.string.planning_title, R.string.loans_title),
    WORTH(R.string.help_worth_question, R.string.help_worth_answer, R.string.planning_title, R.string.worth_gone),
    BACKUP(R.string.help_backup_question, R.string.help_backup_answer, R.string.settings_title, R.string.settings_backup),
    NEW_PHONE(R.string.help_phone_question, R.string.help_phone_answer, R.string.settings_title, R.string.settings_backup),
    BACKUP_PASSWORD(
        R.string.help_password_question, R.string.help_password_answer,
        R.string.settings_title, R.string.settings_backup, R.string.backup_lock_row
    ),
    LOCK(R.string.help_lock_question, R.string.help_lock_answer, R.string.settings_lock),
    CURRENCY(R.string.help_currency_question, R.string.help_currency_answer, R.string.settings_title, R.string.settings_currencies),
    SECOND_RATE(
        R.string.help_second_rate_question, R.string.help_second_rate_answer,
        R.string.settings_title, R.string.settings_currencies, R.string.second_rate_use
    ),
    TRANSFER(R.string.help_transfer_question, R.string.help_transfer_answer),
    TAGS(R.string.help_tags_question, R.string.help_tags_answer, R.string.settings_title, R.string.tags_title, R.string.tag_add),
    EXPORT(
        R.string.help_export_question, R.string.help_export_answer,
        R.string.settings_title, R.string.settings_export, R.string.wallet_menu_export
    ),
    ASK(R.string.help_ask_question, R.string.help_ask_answer, R.string.ask_title, R.string.nav_reports),
    PDF(
        R.string.help_pdf_question, R.string.help_pdf_answer,
        R.string.reports_title, R.string.pdf_title, R.string.pdf_transactions_title
    ),
    YEAR(R.string.help_year_question, R.string.help_year_answer, R.string.reports_title, R.string.year_with_amounts),
    DELETE(R.string.help_delete_question, R.string.help_delete_answer, R.string.settings_title, R.string.settings_delete_data),
    WHERE(R.string.help_where_question, R.string.help_where_answer);

    /** What the question is about, if that is not offered everywhere. */
    val feature: Feature?
        get() = when (this) {
            SENTENCE -> Feature.SENTENCES
            ASK -> Feature.QUESTIONS
            RECEIPT -> Feature.RECEIPTS
            else -> null
        }

    companion object {
        /** Without questions about what the app does not offer in this language. */
        fun shownIn(language: String, offers: (Feature, String) -> Boolean = Feature::isOffered): List<HelpTopic> =
            entries.filter { topic -> topic.feature?.let { offers(it, language) } ?: true }
    }
}
