package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallOutlook
import com.youssefsolh.personalwallet.domain.subscriptions.Subscription
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionList
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsUiState
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsUiState
import java.math.BigDecimal

/** Money that runs short, and subscriptions. */
object SoonSamples {
    private val today = LocalDays.number(SampleData.NOW)
    private val usd = SampleData.usd.unit
    private val bank = CardSamples.open.card.copy(id = "bank", name = "Everyday account", balance = BigDecimal("800.00"), currency = "USD")
    private val visa = CardSamples.open.card

    private fun rule(id: String, amount: String, every: RecurrenceFrequency = RecurrenceFrequency.MONTHLY, category: String = "expense_subscriptions", inDays: Int = 9) =
        RecurringTransaction(
            id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = id, categoryId = category, fromWalletId = "bank",
            toWalletId = null, frequency = every, startDate = LocalDays.start(today + inDays), createdAt = SampleData.NOW, updatedAt = SampleData.NOW
        )

    private fun planned(source: PlannedMoney.Source, day: Long, amount: String) =
        PlannedMoney(source, listOf(day), BigDecimal(amount), "USD", usd, BigDecimal(amount))

    private val phone = Category("expense_internet", "Internet & Phone", "📡", "#0097A7", TransactionType.EXPENSE, isDefault = true)
    private val rent = Category("expense_rent", "Rent/Mortgage", "🏠", "#795548", TransactionType.EXPENSE, isDefault = true)
    private val friend = PersonDebt("d", "Omar", DebtDirection.LENT, BigDecimal("80"), "USD", date = SampleData.NOW, dueDate = SampleData.NOW)

    private fun steps(vararg steps: Triple<PlannedMoney.Source, Int, String>): List<Shortfall.Step> {
        var balance = BigDecimal("800.00")
        return steps.map { (source, inDays, amount) ->
            balance -= BigDecimal(amount)
            Shortfall.Step(planned(source, today + inDays, amount), today + inDays, BigDecimal(amount).negate(), balance, isConverted = false)
        }
    }

    val account = Shortfall(
        subject = Shortfall.Subject.Account(bank), level = Shortfall.Level.ZERO, day = today + 9, missing = BigDecimal("230.00"),
        worst = Shortfall.Missing(today + 12, BigDecimal("642.30")), balance = BigDecimal("800.00"),
        steps = steps(
            Triple(PlannedMoney.Source.Rule(rule("Phone", "30.00", category = phone.id, inDays = 5), phone, null), 5, "30.00"),
            Triple(PlannedMoney.Source.Rule(rule("Rent", "1000.00", category = rent.id), rent, null), 9, "1000.00"),
            Triple(PlannedMoney.Source.Card(visa, null), 12, "412.30")
        ),
        notCounted = listOf(planned(PlannedMoney.Source.Debt(friend), today + 6, "80.00"))
    )
    private val together = account.copy(
        subject = Shortfall.Subject.Everyday("USD", usd, listOf(bank)), worst = null, steps = account.steps.take(2), notCounted = emptyList(), isDoubtful = true
    )
    val low = account.copy(level = Shortfall.Level.LOW, worst = null, steps = account.steps.take(2))
    val shortfalls = ShortfallsUiState(ShortfallOutlook(listOf(account, together)), today)
    val noShortfalls = ShortfallsUiState(ShortfallOutlook(), today)
    private val overdrawn = ShortfallOutlook(belowZero = listOf(bank), withoutBalance = listOf(bank.copy(id = "new", name = "New account")), notEnough = listOf(bank.copy(id = "cash", name = "Cash")),
        notCounted = listOf(planned(PlannedMoney.Source.Debt(friend), today - 30, "80.00")))
    val belowZero = ShortfallsUiState(overdrawn, today)
    val unknown = ShortfallsUiState(ShortfallOutlook(isUnknown = true), today)

    val trial = rule("Audiobooks", "14.95", inDays = 3).copy(isSubscription = true, trialEndsOn = today + 2)

    private val list = SubscriptionList(SampleData.NOW, listOf(SampleData.usd), listOf(phone, rent), listOf(bank)).of(
        listOf(
            rule("Music", "11.99").copy(isSubscription = true, previousAmount = BigDecimal("9.99"), amountChangedOn = today - 40),
            rule("Newspaper", "4.50", RecurrenceFrequency.WEEKLY).copy(isSubscription = true),
            trial,
            rule("Cloud storage", "99.00", RecurrenceFrequency.YEARLY, inDays = 200),
            rule("Gym", "29.00").copy(isSubscription = true, isPaused = true),
            rule("Films", "15.49", inDays = -60).copy(isSubscription = true, nextIndex = 2, endDate = LocalDays.start(today - 20))
        )
    )
    val subscriptions = SubscriptionsUiState(
        list.copy(
            active = list.active.map {
                if (it.rule.id == "Music") it.copy(otherPrice = Subscription.OtherPrice(BigDecimal("12.99"), 0)) else it
            }
        )
    )
    val noSubscriptions = SubscriptionsUiState(SubscriptionList(SampleData.NOW, listOf(SampleData.usd), emptyList(), emptyList()).of(emptyList()))
}
