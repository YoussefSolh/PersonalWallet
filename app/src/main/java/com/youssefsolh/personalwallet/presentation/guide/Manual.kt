package com.youssefsolh.personalwallet.presentation.guide

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.forSearch
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.ui.theme.Tone

/** One step of a chapter. The [names] of buttons and pages are taken from the app itself, so the two always agree. */
class ManualStep(@param:StringRes val text: Int, @param:StringRes vararg val names: Int)

/** The chapters in the order in which somebody needs them. Every question of [HelpTopic] belongs to one of them. */
enum class ManualChapter(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    @param:DrawableRes val icon: Int,
    val tone: Tone,
    val picture: MiniPage,
    val steps: List<ManualStep>,
    val questions: List<HelpTopic>,
    /** What shows it on the real pages. */
    val tour: GuideTour? = null
) {
    START(
        R.string.manual_start_title, R.string.manual_start_summary, R.drawable.symbol_star, Tone.YELLOW,
        MiniPage(MiniPart.TOTAL, MiniPart.LINES, MiniPart.ADD, MiniPart.TABS, marked = 2),
        listOf(
            ManualStep(R.string.manual_start_1),
            ManualStep(R.string.manual_start_2, R.string.action_add),
            ManualStep(R.string.manual_start_3, R.string.nav_home, R.string.nav_reports)
        ),
        listOf(HelpTopic.MISTAKE),
        GuideTour.FIRST_STEPS
    ),
    ENTRIES(
        R.string.manual_entries_title, R.string.manual_entries_summary, R.drawable.symbol_receipt_long, Tone.ORANGE,
        MiniPage(MiniPart.FIELD, MiniPart.SQUARES, MiniPart.BUTTON, marked = 1),
        listOf(
            ManualStep(R.string.manual_entries_1, R.string.action_add),
            ManualStep(R.string.manual_entries_2),
            ManualStep(R.string.manual_entries_3),
            ManualStep(R.string.manual_entries_4, R.string.wallet_transactions, R.string.deleted_title),
            ManualStep(R.string.manual_entries_5, R.string.settings_title, R.string.settings_categories, R.string.settings_icon_style)
        ),
        listOf(HelpTopic.SENTENCE, HelpTopic.RECEIPT, HelpTopic.SPLIT, HelpTopic.SHARED, HelpTopic.TAGS),
        GuideTour.ENTRY
    ),
    WALLETS(
        R.string.manual_wallets_title, R.string.manual_wallets_summary, R.drawable.symbol_account_balance_wallet, Tone.BLUE,
        MiniPage(MiniPart.TOTAL, MiniPart.LINES, MiniPart.BUTTON, MiniPart.TABS, marked = 2),
        listOf(
            ManualStep(R.string.manual_wallets_1, R.string.dashboard_add_wallet),
            ManualStep(R.string.manual_wallets_2, R.string.compare_title),
            ManualStep(R.string.manual_wallets_3, R.string.type_transfer),
            ManualStep(R.string.manual_wallets_4, R.string.card_pay_bill)
        ),
        listOf(
            HelpTopic.BALANCE, HelpTopic.MATCH, HelpTopic.DEBIT_CARD, HelpTopic.CARD, HelpTopic.INSTALMENTS, HelpTopic.SAVINGS_ACCOUNT,
            HelpTopic.HELD_MONEY
        ),
        GuideTour.WALLETS
    ),
    CURRENCIES(
        R.string.manual_currencies_title, R.string.manual_currencies_summary, R.drawable.symbol_currency_exchange, Tone.TEAL,
        MiniPage(MiniPart.FIELD, MiniPart.FIELD, MiniPart.LINES, marked = 1),
        listOf(
            ManualStep(R.string.manual_currencies_1),
            ManualStep(R.string.manual_currencies_2, R.string.settings_title, R.string.settings_currencies),
            ManualStep(R.string.manual_currencies_3)
        ),
        listOf(HelpTopic.CURRENCY, HelpTopic.SECOND_RATE)
    ),
    PLANNING(
        R.string.manual_planning_title, R.string.manual_planning_summary, R.drawable.symbol_edit_calendar, Tone.GREEN,
        MiniPage(MiniPart.BARS, MiniPart.LINES, MiniPart.TABS, marked = 0),
        listOf(
            ManualStep(R.string.manual_planning_1, R.string.planning_title),
            ManualStep(R.string.manual_planning_2),
            ManualStep(R.string.manual_planning_3),
            ManualStep(R.string.manual_planning_4, R.string.left_title),
            ManualStep(R.string.manual_planning_5, R.string.planning_title, R.string.forecast_title, R.string.forecast_weeks),
            ManualStep(R.string.manual_planning_6, R.string.subs_yes, R.string.category_expense_subscriptions, R.string.planning_title)
        ),
        listOf(HelpTopic.BUDGET, HelpTopic.BILL, HelpTopic.LEFT, HelpTopic.WORTH),
        GuideTour.BUDGETS
    ),
    REMINDERS(
        R.string.manual_reminders_title, R.string.manual_reminders_summary, R.drawable.symbol_notifications, Tone.RED,
        MiniPage(MiniPart.SWITCH, MiniPart.SWITCH, MiniPart.FIELD, marked = 0),
        listOf(
            ManualStep(R.string.manual_reminders_1, R.string.settings_title, R.string.reminders_title),
            ManualStep(R.string.manual_reminders_2, R.string.reminders_title),
            ManualStep(R.string.manual_reminders_3, R.string.nav_home),
            ManualStep(R.string.manual_reminders_4),
            ManualStep(R.string.manual_reminders_5)
        ),
        emptyList(),
        GuideTour.REMINDERS
    ),
    DEBTS(
        R.string.manual_debts_title, R.string.manual_debts_summary, R.drawable.symbol_handshake, Tone.PINK,
        MiniPage(MiniPart.LINES, MiniPart.ADD, marked = 0),
        listOf(
            ManualStep(R.string.manual_debts_1, R.string.planning_title, R.string.debts_title),
            ManualStep(R.string.manual_debts_2),
            ManualStep(R.string.manual_debts_3)
        ),
        listOf(HelpTopic.TRANSFER, HelpTopic.LOANS)
    ),
    GROUPS(
        R.string.circles_title, R.string.manual_group_summary, R.drawable.symbol_autorenew, Tone.TEAL,
        MiniPage(MiniPart.TOTAL, MiniPart.BUTTON, MiniPart.LINES, marked = 1),
        listOf(
            ManualStep(R.string.manual_group_1, R.string.planning_title, R.string.circle_add),
            ManualStep(R.string.manual_group_2),
            ManualStep(R.string.manual_group_3, R.string.circle_paid, R.string.circle_got, R.string.circle_kept_back_title),
            ManualStep(R.string.manual_group_4, R.string.circle_organiser_title, R.string.circle_send_list),
            ManualStep(R.string.manual_group_5),
            ManualStep(R.string.manual_group_6)
        ),
        emptyList()
    ),
    REPORTS(
        R.string.manual_reports_title, R.string.manual_reports_summary, R.drawable.symbol_pie_chart, Tone.PURPLE,
        MiniPage(MiniPart.CHART, MiniPart.BARS, MiniPart.TABS, marked = 0),
        listOf(
            ManualStep(R.string.manual_reports_1, R.string.nav_reports),
            ManualStep(R.string.manual_reports_2),
            ManualStep(R.string.manual_reports_3, R.string.wallet_transactions)
        ),
        listOf(HelpTopic.ASK, HelpTopic.YEAR, HelpTopic.PDF, HelpTopic.EXPORT)
    ),
    BACKUP(
        R.string.manual_backup_title, R.string.manual_backup_summary, R.drawable.symbol_shield, Tone.BLUE,
        MiniPage(MiniPart.TOTAL, MiniPart.BUTTON, MiniPart.SWITCH, marked = 1),
        listOf(
            ManualStep(R.string.manual_backup_1, R.string.settings_title, R.string.settings_backup),
            ManualStep(R.string.manual_backup_2),
            ManualStep(R.string.manual_backup_3)
        ),
        listOf(HelpTopic.BACKUP, HelpTopic.NEW_PHONE, HelpTopic.BACKUP_PASSWORD),
        GuideTour.BACKUP
    ),
    PRIVACY(
        R.string.manual_privacy_title, R.string.manual_privacy_summary, R.drawable.symbol_lock, Tone.GRAY,
        MiniPage(MiniPart.TOTAL, MiniPart.SWITCH, MiniPart.LINES, marked = 1),
        listOf(
            ManualStep(R.string.manual_privacy_1, R.string.nav_home),
            ManualStep(R.string.manual_privacy_2, R.string.settings_title, R.string.settings_lock)
        ),
        listOf(HelpTopic.LOCK, HelpTopic.WHERE, HelpTopic.DELETE)
    )
}

/** What the search has found, in the order of the manual. */
data class ManualHits(val chapters: List<ManualChapter>, val questions: List<HelpTopic>) {
    val isEmpty: Boolean get() = chapters.isEmpty() && questions.isEmpty()
}

/** The words of the manual in the language of the screen, as they are looked through. */
class ManualIndex(chapters: Map<ManualChapter, List<String>>, questions: Map<HelpTopic, List<String>>) {
    private val chapters = chapters.mapValues { (_, texts) -> texts.joinToString(" ").forSearch() }
    private val questions = questions.mapValues { (_, texts) -> texts.joinToString(" ").forSearch() }

    /** What has every word of [query] somewhere in it, or a part of a longer word. */
    fun find(query: String): ManualHits {
        val words = query.forSearch().split(' ').filter { it.isNotBlank() }
        fun <T> Map<T, String>.found(): List<T> = filterValues { text -> words.all { it in text } }.keys.toList()
        return ManualHits(chapters.found(), questions.found())
    }
}
