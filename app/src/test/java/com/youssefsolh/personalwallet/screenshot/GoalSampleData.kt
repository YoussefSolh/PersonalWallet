package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.domain.util.GoalPlanner
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.presentation.goals.GoalFormUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyMode
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalTransfer
import com.youssefsolh.personalwallet.presentation.goals.GoalUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalsUiState
import com.youssefsolh.personalwallet.presentation.goals.RegularTransfer
import java.math.BigDecimal
import java.util.TimeZone

/** Savings goals as of [SampleData.NOW], for the pictures. */
object GoalSampleData {

    private const val DAY = 24L * 60 * 60 * 1000
    private const val NOW = SampleData.NOW
    private val utc = TimeZone.getTimeZone("UTC")

    /** 1 July 2026, the last moment of the day. */
    private const val SUMMER = 1_782_950_399_999L

    private fun wallet(
        id: String,
        name: String,
        saved: String,
        target: String,
        date: Long? = null,
        currency: Currency = SampleData.usd,
        opening: String = "0",
        created: Long = NOW - 72 * DAY,
        kind: WalletKind = WalletKind.SAVINGS
    ) = Wallet(
        id = id,
        name = name,
        balance = BigDecimal(saved),
        openingBalance = BigDecimal(opening),
        currency = currency.code,
        currencySymbol = currency.shownSymbol,
        currencyDecimals = currency.decimals,
        createdAt = created,
        updatedAt = NOW,
        kind = kind,
        goalAmount = BigDecimal(target),
        goalDate = date
    )

    private fun goal(wallet: Wallet, history: List<Transaction> = emptyList()) =
        SavingsGoal(wallet, GoalPlanner.plan(wallet, history, NOW, Periods(zone = utc)))

    private fun transfer(id: String, amount: String, from: String, to: String, daysAgo: Int) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        type = TransactionType.TRANSFER,
        description = "",
        categoryId = SystemCategories.TRANSFER,
        fromWalletId = from,
        toWalletId = to,
        timestamp = NOW - daysAgo * DAY,
        destinationAmount = BigDecimal(amount)
    )

    private val everyday = SampleData.wallets[0]

    private val holidayHistory = listOf(
        transfer("t1", "120.00", from = "w1", to = "holiday", daysAgo = 3),
        transfer("t2", "20.00", from = "holiday", to = "w1", daysAgo = 20),
        transfer("t3", "200.00", from = "w1", to = "holiday", daysAgo = 41)
    )

    /** A month was left out, so it is behind. */
    private val holiday = goal(
        wallet("holiday", "🏖️ Holiday", saved = "340.00", target = "1200.00", date = SUMMER, opening = "40.00"), holidayHistory
    )
    /** 300 in each of the last six months, a little more than was needed. */
    private val car = goal(
        wallet("car", "🚗 A new car", saved = "3900.00", target = "8000.00", date = SUMMER + 548 * DAY, created = NOW - 200 * DAY),
        history = (0..5).map { transfer("c$it", "300.00", from = "w1", to = "car", daysAgo = 10 + 30 * it) }
    )
    private val rainyDay = goal(wallet("rain", "☔ Rainy day", saved = "1250.00", target = "3000.00", currency = SampleData.eur))
    private val presents = goal(wallet("presents", "🎁 Presents", saved = "300.00", target = "300.00"))
    private val bicycle = SavingsGoal(
        wallet("bicycle", "🚲 Bicycle", saved = "0.00", target = "450.00", kind = WalletKind.FINISHED_GOAL)
    )

    val overview = GoalsOverview(
        open = listOf(holiday, car, rainyDay, presents),
        finished = listOf(bicycle),
        putAside = BigDecimal("5898.70"),
        defaultCurrency = SampleData.usd
    )

    val list = GoalsUiState(overview = overview, isLoading = false)

    val empty = GoalsUiState(overview = GoalsOverview(defaultCurrency = SampleData.usd), isLoading = false)

    private val monthly = RecurringTransaction(
        id = "r",
        amount = BigDecimal("100.00"),
        type = TransactionType.TRANSFER,
        description = "",
        categoryId = SystemCategories.TRANSFER,
        fromWalletId = "w1",
        toWalletId = "holiday",
        frequency = RecurrenceFrequency.MONTHLY,
        startDate = NOW + 17 * DAY
    )

    /** Each of these transfers was on a day of its own. */
    private fun days(goal: SavingsGoal, history: List<Transaction>) = history.map { transfer ->
        val row = ListedTransaction(
            item = TransactionWithCategory(
                transaction = transfer,
                category = SystemCategories.all().first { it.id == transfer.categoryId },
                currentWalletId = goal.id,
                unit = goal.wallet.unit
            ),
            fromWalletName = if (transfer.fromWalletId == goal.id) goal.wallet.name else everyday.name,
            toWalletName = if (transfer.toWalletId == goal.id) goal.wallet.name else everyday.name,
            isFromGoal = transfer.fromWalletId == goal.id,
            isToGoal = transfer.toWalletId == goal.id
        )
        TransactionDay(
            start = LocalDays.start(LocalDays.number(transfer.timestamp, utc), utc),
            rows = listOf(row),
            total = if (row.item.isIncoming) transfer.amount else transfer.amount.negate()
        )
    }

    val detail = GoalUiState(
        goal = holiday,
        history = days(holiday, holidayHistory),
        today = NOW,
        regularTransfers = listOf(RegularTransfer(monthly, everyday)),
        isLoading = false
    )

    val reached = GoalUiState(
        goal = presents,
        history = days(presents, listOf(transfer("t4", "300.00", from = "w1", to = "presents", daysAgo = 1))),
        today = NOW,
        regularTransfers = listOf(RegularTransfer(monthly.copy(toWalletId = "presents"), everyday)),
        isLoading = false
    )

    val finished = GoalUiState(
        goal = bicycle,
        history = days(
            bicycle,
            listOf(
                transfer("t5", "450.00", from = "bicycle", to = "w1", daysAgo = 5),
                transfer("t6", "450.00", from = "w1", to = "bicycle", daysAgo = 90)
            )
        ),
        today = NOW,
        isLoading = false
    )

    val form = GoalFormUiState(
        symbol = "🏖️",
        name = "Holiday",
        target = "1200",
        currencyCode = "USD",
        currencies = listOf(SampleData.usd, SampleData.eur),
        date = SUMMER,
        alreadySaved = "40",
        preview = goal(wallet("new", "", saved = "40.00", target = "1200.00", date = SUMMER, created = NOW)).plan
    )

    private val choices = SampleData.wallets + holiday.wallet

    /** From a wallet in another currency, which shows both amounts. */
    val putAside = GoalMoneyUiState(
        mode = GoalMoneyMode.PUT_ASIDE,
        goal = holiday,
        transfer = GoalTransfer(
            wallets = choices,
            currencies = listOf(SampleData.usd, SampleData.eur),
            fromWalletId = "w3",
            toWalletId = "holiday",
            amount = "85.87",
            isLoading = false
        )
    )

    val regularly = GoalMoneyUiState(
        mode = GoalMoneyMode.REGULARLY,
        goal = holiday,
        transfer = GoalTransfer(
            wallets = choices,
            currencies = listOf(SampleData.usd, SampleData.eur),
            fromWalletId = "w1",
            toWalletId = "holiday",
            amount = "215.00",
            isLoading = false
        ),
        firstDate = NOW
    )

    private val arabicNames = mapOf(
        "Holiday" to "عطلة الصيف", "A new car" to "سيارة جديدة", "Rainy day" to "وقت الحاجة", "Presents" to "هدايا", "Bicycle" to "دراجة"
    )

    private fun SavingsGoal.inArabic() =
        copy(wallet = wallet.copy(name = GoalLabel(symbol, arabicNames.getValue(name)).text))

    private fun TransactionDay.inArabic(goal: SavingsGoal) = copy(
        rows = rows.map { row ->
            fun name(walletId: String?) = if (walletId == goal.id) goal.inArabic().wallet.name else "الحساب اليومي"
            row.copy(
                fromWalletName = name(row.item.transaction.fromWalletId),
                toWalletName = name(row.item.transaction.toWalletId)
            )
        }
    )

    fun GoalUiState.inArabic() = copy(
        goal = goal?.inArabic(),
        history = history.map { it.inArabic(goal!!) },
        regularTransfers = regularTransfers.map { it.copy(wallet = it.wallet?.copy(name = "الحساب اليومي")) }
    )

    fun GoalsUiState.inArabic() = copy(
        overview = overview.copy(open = overview.open.map { it.inArabic() }, finished = overview.finished.map { it.inArabic() })
    )
}
