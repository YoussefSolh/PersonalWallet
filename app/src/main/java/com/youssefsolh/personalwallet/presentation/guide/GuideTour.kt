package com.youssefsolh.personalwallet.presentation.guide

import androidx.annotation.StringRes
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardRoute
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.PlanningRoute
import com.youssefsolh.personalwallet.presentation.navigation.SettingsRoute
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetRoute
import com.youssefsolh.personalwallet.presentation.planning.RemindersRoute

/** What a tour can point at. A screen marks the place with [guideTarget]. */
enum class GuideTarget {
    // Home
    FIRST_BALANCE, ADD, ADD_WALLET, LATEST, TOTAL, WALLETS, BELL, SETTINGS,

    // The form of a transaction
    AMOUNT, CATEGORY, SENTENCE, SPLIT, SAVE_ENTRY,

    // The form of a wallet
    WALLET_KIND, WALLET_NAME, WALLET_BALANCE, CARD_DAYS, WALLET_CURRENCY, SAVE_WALLET,

    // Planning and the form of a budget
    ADD_BUDGET, BUDGETS, BUDGET_PURPOSE, BUDGET_AMOUNT, SAVE_BUDGET,

    // Settings and the pages behind it
    REMINDERS_ROW, REMINDER_KINDS, CARD_REMINDERS, PLAN_WHEN, PLAN_HOW, BACKUP_ROW, BACKUP_STATE, BACKUP_FOLDER, BACKUP_DRIVE, BACKUP_PASSWORD
}

/** The pages a tour leads over. */
enum class GuidePlace(
    /** How the tour gets there by itself, or null when only a tap of the user leads there. */
    val route: Any?,
    val tab: TopLevelTab? = null,
    /** Something can be entered there. It is not left without the question the form itself asks. */
    val isForm: Boolean = false,
    /** The button that saves a form. */
    val save: GuideTarget? = null,
    val isAt: (NavDestination) -> Boolean
) {
    HOME(HomeRoute, tab = TopLevelTab.HOME, isAt = { it.hasRoute<HomeRoute>() }),
    PLANNING(PlanningRoute, tab = TopLevelTab.PLANNING, isAt = { it.hasRoute<PlanningRoute>() }),
    SETTINGS(SettingsRoute, isAt = { it.hasRoute<SettingsRoute>() }),
    REMINDERS(RemindersRoute, isAt = { it.hasRoute<RemindersRoute>() }),
    CARD_PLAN(CardPlanRoute(), isAt = { it.hasRoute<CardPlanRoute>() }),
    BACKUP(BackupRoute, isAt = { it.hasRoute<BackupRoute>() }),
    ENTRY(AddTransactionRoute(), isForm = true, save = GuideTarget.SAVE_ENTRY, isAt = { it.hasRoute<AddTransactionRoute>() }),
    NEW_WALLET(AddWalletRoute, isForm = true, save = GuideTarget.SAVE_WALLET, isAt = { it.hasRoute<AddWalletRoute>() }),
    WALLET(null, isForm = true, save = GuideTarget.SAVE_WALLET, isAt = { it.hasRoute<EditWalletRoute>() }),

    /** Whoever says that the new wallet is a debit card gets here. */
    DEBIT_CARD(null, isForm = true, save = GuideTarget.SAVE_WALLET, isAt = { it.hasRoute<DebitCardRoute>() }),
    BUDGET(EditBudgetRoute(), isForm = true, save = GuideTarget.SAVE_BUDGET, isAt = { it.hasRoute<EditBudgetRoute>() });

    companion object {
        fun of(destination: NavDestination): GuidePlace? = entries.firstOrNull { it.isAt(destination) }
    }
}

/** What the user is asked to do at one place on the screen. */
enum class GuideAction {
    /** Tap it, which opens the page the tour goes on with. Without it there is no way into the step. */
    OPEN,

    /** Write something into it. The tour goes on when the user leaves the field, or with "Next". */
    FILL,

    /** Choose one of what is there. What there was to choose from may be gone after that. */
    CHOOSE,

    /** Tap it, which saves the form and closes it. The tour never does that. */
    SAVE,

    /** Only read what it is. The words may not ask for a tap: nothing happens there while the tour speaks of it. */
    LOOK,

    /** Change it, or leave it as it is. The tour goes on with "Next". */
    TRY,

    /** A question of the tour itself, with nothing on the screen to point at. Yes leads to the next page. */
    ASK
}

/** One place on the screen and what is said about it. The [names] stand in the text as the app itself writes them. */
class GuideMove(
    val place: GuidePlace,
    val target: GuideTarget?,
    val action: GuideAction,
    @param:StringRes val text: Int,
    @param:StringRes vararg val names: Int,
    /** The form can't be saved without it, so there is no going on before something is there. */
    val isNeeded: Boolean = false
)

/** What a tour has to know of the user's data to ask the right things. */
data class GuideFacts(
    /** There is a card, a bill or something else that has to be paid on a certain day. */
    val hasDueDates: Boolean = false
)

/** What people count as one step: something they get done, over one or more moves. */
class GuideStep(val moves: List<GuideMove>, val isFor: (GuideFacts) -> Boolean = { true }) {
    constructor(vararg moves: GuideMove) : this(moves.toList())
}

private val PURSE = GuideStep(
    GuideMove(GuidePlace.HOME, GuideTarget.FIRST_BALANCE, GuideAction.OPEN, R.string.guide_purse),
    GuideMove(GuidePlace.WALLET, GuideTarget.WALLET_BALANCE, GuideAction.FILL, R.string.guide_purse_amount),
    GuideMove(GuidePlace.WALLET, GuideTarget.SAVE_WALLET, GuideAction.SAVE, R.string.guide_purse_save)
)

private val ELSEWHERE = GuideStep(
    GuideMove(GuidePlace.HOME, GuideTarget.ADD_WALLET, GuideAction.OPEN, R.string.guide_elsewhere),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.WALLET_KIND, GuideAction.CHOOSE, R.string.guide_wallet_kind, isNeeded = true),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.WALLET_NAME, GuideAction.FILL, R.string.guide_wallet_name, isNeeded = true),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.WALLET_BALANCE, GuideAction.FILL, R.string.guide_wallet_balance),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.CARD_DAYS, GuideAction.FILL, R.string.guide_card_days),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.WALLET_CURRENCY, GuideAction.LOOK, R.string.guide_wallet_currency),
    GuideMove(GuidePlace.NEW_WALLET, GuideTarget.SAVE_WALLET, GuideAction.SAVE, R.string.guide_wallet_save)
)

private val EXPENSE = GuideStep(
    GuideMove(GuidePlace.HOME, GuideTarget.ADD, GuideAction.OPEN, R.string.guide_expense),
    GuideMove(GuidePlace.ENTRY, GuideTarget.AMOUNT, GuideAction.FILL, R.string.guide_expense_amount, isNeeded = true),
    GuideMove(GuidePlace.ENTRY, GuideTarget.CATEGORY, GuideAction.CHOOSE, R.string.guide_expense_category, isNeeded = true),
    GuideMove(GuidePlace.ENTRY, GuideTarget.SAVE_ENTRY, GuideAction.SAVE, R.string.guide_expense_save, R.string.action_save)
)

private val SEEN_ON_HOME = GuideStep(
    GuideMove(GuidePlace.HOME, GuideTarget.LATEST, GuideAction.LOOK, R.string.guide_latest),
    GuideMove(GuidePlace.HOME, GuideTarget.TOTAL, GuideAction.LOOK, R.string.guide_total)
)

private val REMINDER = GuideStep(
    listOf(
        GuideMove(GuidePlace.HOME, target = null, GuideAction.ASK, R.string.guide_remind),
        GuideMove(GuidePlace.REMINDERS, GuideTarget.REMINDER_KINDS, GuideAction.LOOK, R.string.guide_remind_kinds)
    ),
    isFor = { it.hasDueDates }
)

private val WHERE_THE_MANUAL_IS = GuideStep(
    listOf(GuideMove(GuidePlace.HOME, GuideTarget.SETTINGS, GuideAction.LOOK, R.string.guide_manual, R.string.manual_title)),
    isFor = { !it.hasDueDates }
)

enum class GuideTour(val steps: List<GuideStep>) {
    /** For someone who has just begun: from an empty app to one that says something true. */
    FIRST_STEPS(listOf(PURSE, ELSEWHERE, EXPENSE, SEEN_ON_HOME, REMINDER, WHERE_THE_MANUAL_IS)),

    WALLETS(
        listOf(
            ELSEWHERE,
            GuideStep(GuideMove(GuidePlace.HOME, GuideTarget.WALLETS, GuideAction.LOOK, R.string.guide_wallets_list)),
            GuideStep(
                GuideMove(
                    GuidePlace.HOME, GuideTarget.ADD, GuideAction.LOOK, R.string.guide_wallets_transfer,
                    R.string.action_add, R.string.type_transfer
                )
            )
        )
    ),

    REMINDERS(
        listOf(
            GuideStep(
                GuideMove(GuidePlace.HOME, GuideTarget.SETTINGS, GuideAction.OPEN, R.string.guide_reminders_open),
                GuideMove(GuidePlace.SETTINGS, GuideTarget.REMINDERS_ROW, GuideAction.OPEN, R.string.guide_tap_here),
                GuideMove(GuidePlace.REMINDERS, GuideTarget.REMINDER_KINDS, GuideAction.LOOK, R.string.guide_remind_kinds)
            ),
            GuideStep(
                GuideMove(GuidePlace.REMINDERS, GuideTarget.CARD_REMINDERS, GuideAction.OPEN, R.string.guide_cards_open),
                GuideMove(GuidePlace.CARD_PLAN, GuideTarget.PLAN_WHEN, GuideAction.TRY, R.string.guide_cards_when),
                GuideMove(GuidePlace.CARD_PLAN, GuideTarget.PLAN_HOW, GuideAction.LOOK, R.string.guide_cards_how)
            ),
            GuideStep(GuideMove(GuidePlace.HOME, GuideTarget.BELL, GuideAction.LOOK, R.string.guide_bell))
        )
    ),

    BACKUP(
        listOf(
            GuideStep(
                GuideMove(GuidePlace.HOME, GuideTarget.SETTINGS, GuideAction.OPEN, R.string.guide_backup_open),
                GuideMove(GuidePlace.SETTINGS, GuideTarget.BACKUP_ROW, GuideAction.OPEN, R.string.guide_tap_here),
                GuideMove(GuidePlace.BACKUP, GuideTarget.BACKUP_STATE, GuideAction.LOOK, R.string.guide_backup_state)
            ),
            GuideStep(GuideMove(GuidePlace.BACKUP, GuideTarget.BACKUP_FOLDER, GuideAction.TRY, R.string.guide_backup_folder)),
            GuideStep(GuideMove(GuidePlace.BACKUP, GuideTarget.BACKUP_DRIVE, GuideAction.LOOK, R.string.guide_backup_drive)),
            GuideStep(GuideMove(GuidePlace.BACKUP, GuideTarget.BACKUP_PASSWORD, GuideAction.LOOK, R.string.guide_backup_password))
        )
    ),

    BUDGETS(
        listOf(
            GuideStep(
                GuideMove(GuidePlace.PLANNING, GuideTarget.ADD_BUDGET, GuideAction.OPEN, R.string.guide_budget_open),
                GuideMove(GuidePlace.BUDGET, GuideTarget.BUDGET_PURPOSE, GuideAction.CHOOSE, R.string.guide_budget_purpose, isNeeded = true),
                GuideMove(GuidePlace.BUDGET, GuideTarget.BUDGET_AMOUNT, GuideAction.FILL, R.string.guide_budget_amount, isNeeded = true),
                GuideMove(GuidePlace.BUDGET, GuideTarget.SAVE_BUDGET, GuideAction.SAVE, R.string.guide_budget_save)
            ),
            GuideStep(GuideMove(GuidePlace.PLANNING, GuideTarget.BUDGETS, GuideAction.LOOK, R.string.guide_budget_list))
        )
    ),

    /** Quicker and finer ways to enter something. */
    ENTRY(
        listOf(
            GuideStep(
                GuideMove(GuidePlace.HOME, GuideTarget.ADD, GuideAction.OPEN, R.string.guide_entry_open),
                GuideMove(
                    GuidePlace.ENTRY, GuideTarget.SENTENCE, GuideAction.LOOK, R.string.guide_entry_sentence, R.string.sentence_example
                )
            ),
            GuideStep(
                // Only then there is something to split
                GuideMove(GuidePlace.ENTRY, GuideTarget.CATEGORY, GuideAction.CHOOSE, R.string.guide_expense_category, isNeeded = true),
                GuideMove(GuidePlace.ENTRY, GuideTarget.SPLIT, GuideAction.LOOK, R.string.guide_entry_split, R.string.split_action)
            )
        )
    )
}
