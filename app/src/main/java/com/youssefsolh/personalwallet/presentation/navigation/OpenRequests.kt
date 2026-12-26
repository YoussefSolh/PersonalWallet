package com.youssefsolh.personalwallet.presentation.navigation

import android.os.SystemClock
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.alerts.AlertsRoute
import com.youssefsolh.personalwallet.presentation.alerts.CardsLaterRoute
import com.youssefsolh.personalwallet.presentation.cards.PayCardRoute
import com.youssefsolh.personalwallet.presentation.circles.CircleRoute
import com.youssefsolh.personalwallet.presentation.circles.CirclesRoute
import com.youssefsolh.personalwallet.presentation.left.LeftRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.presentation.planning.BillsLaterRoute
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsRoute
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Every screen that a notification, an app shortcut or the widget can open, by the name that
 * stands in its intent. Nothing else can be asked for from outside the app's own screens.
 */
enum class OutsideScreen(val route: (id: String?) -> Any?) {
    /** The form for a new transaction, empty. */
    ADD_EXPENSE({ AddTransactionRoute() }),
    ADD_INCOME({ AddTransactionRoute(type = TransactionType.INCOME.name) }),

    /** One bill that is due, to add or to skip it. */
    BILL({ id -> id?.let { BillRoute(it) } }),

    /** The list of bills and recurring transactions. */
    RECURRING({ RecurringRoute }),

    /** The same list, after "Later" was tapped while app lock is on. */
    BILLS_LATER({ BillsLaterRoute }),
    TRANSACTIONS({ TransactionsRoute }),

    /** One debt with a person. */
    DEBT({ id -> id?.let { PersonDebtRoute(it) } }),
    DEBTS({ DebtsRoute }),

    /** One savings circle, for a payment that is due, and the list of all. */
    CIRCLE({ id -> id?.let { CircleRoute(it) } }),
    CIRCLES({ CirclesRoute }),

    /** Where the widgets with what is left until pay day and with the budgets lead. */
    LEFT({ LeftRoute }),
    BUDGETS({ BudgetsRoute }),

    /** Where money runs short, and the subscriptions, for the end of a free trial. */
    RUNS_SHORT({ ShortfallsRoute }),
    SUBSCRIPTIONS({ SubscriptionsRoute }),

    /** One wallet, for the bill of a credit card. */
    WALLET({ id -> id?.let { WalletDetailRoute(it) } }),

    /** The transfer that pays the bill of a card, filled in. */
    PAY_CARD({ id -> id?.let { PayCardRoute.fromId(it) } }),

    /** The list of notifications. */
    ALERTS({ AlertsRoute }),

    /** The same, after "Remind me tomorrow" was tapped while app lock is on. */
    CARDS_LATER({ CardsLaterRoute }),

    /** Where all wallets are. */
    HOME({ HomeRoute })
}

/**
 * Where the app should go next because somebody tapped a notification, a shortcut or the widget.
 *
 * A request waits here, in memory, until the app is unlocked and shows its screens. It does not
 * come with the intent that starts MainActivity: every app on the phone can start that one, so
 * nothing it brings along is looked at. See [OpenScreenActivity] for the way in.
 */
object OpenRequests {
    /** Who comes back later than that has something else in mind. */
    internal const val MAX_WAIT_MS = 5 * 60_000L

    /** Not a data class: the same screen can be asked for twice in a row. */
    class Request internal constructor(internal val route: Any, internal val askedAt: Long)

    private val _pending = MutableStateFlow<Request?>(null)
    val pending: StateFlow<Request?> = _pending.asStateFlow()

    /** The time since the phone was started, so tests can set it. */
    internal var clock: () -> Long = SystemClock::elapsedRealtime

    fun ask(route: Any) {
        _pending.value = Request(route, clock())
    }

    /** The route to open. It is handed out once, and not at all when it has waited for too long. */
    fun take(): Any? {
        val request = _pending.getAndUpdate { null } ?: return null
        return request.route.takeIf { clock() - request.askedAt <= MAX_WAIT_MS }
    }
}
