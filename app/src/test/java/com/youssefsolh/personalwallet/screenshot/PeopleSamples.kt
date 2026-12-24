package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.util.DebtTotal
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.openBalances
import com.youssefsolh.personalwallet.presentation.people.PaymentSide
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentUiState
import com.youssefsolh.personalwallet.presentation.people.PersonUiState
import com.youssefsolh.personalwallet.presentation.people.RenameForm
import com.youssefsolh.personalwallet.presentation.people.StatementUiState
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonDebtsUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.PersonRow
import com.youssefsolh.personalwallet.presentation.viewmodel.unitOf
import java.math.BigDecimal

/** Debts with people for the pictures. Sums and orders come from the app's own rules. */
object PeopleSamples {

    private const val NOW = SampleData.NOW
    private const val DAY = LocalDays.DAY_MILLIS

    /** Nobody knows what the points of a barter club are worth in dollars. */
    private val points = Currency(code = "PTS", name = "Points", symbol = "Pts", exchangeRateToDefault = BigDecimal.ZERO, decimals = 0)
    private val currencies = listOf(SampleData.usd, SampleData.eur, points)
    private val units = currencies.associate { it.code to it.unit }

    private var count = 0

    /** [payments] are amounts with the days before now on which they were made, the newest first. */
    private fun debt(
        person: String,
        direction: DebtDirection,
        amount: String,
        daysAgo: Int,
        description: String = "",
        dueIn: Int? = null,
        currency: String = "USD",
        payments: List<Pair<String, Int>> = emptyList()
    ): PersonDebtWithPayments {
        val id = "debt-${count++}"
        val date = NOW - daysAgo * DAY
        return PersonDebtWithPayments(
            debt = PersonDebt(
                id = id, person = person, direction = direction, amount = BigDecimal(amount), currency = currency,
                description = description, date = date, dueDate = dueIn?.let { NOW + it * DAY }, transactionId = "t-$id",
                createdAt = date, updatedAt = date
            ),
            payments = payments.mapIndexed { index, (paid, paidDaysAgo) ->
                val paidOn = NOW - paidDaysAgo * DAY
                DebtPayment("$id-$index", id, BigDecimal(paid), paidOn, "t-$id-$index", createdAt = paidOn)
            }
        )
    }

    private fun debtsWithSam(name: String, tickets: String, lunch: String, taxi: String, books: String) = listOf(
        debt(name, LENT, "120.00", daysAgo = 30, tickets, dueIn = -2, payments = listOf("45.00" to 5)),
        debt(name, LENT, "15.50", daysAgo = 3, lunch),
        debt(
            name, LENT, "200.00", daysAgo = 75, dueIn = 20,
            payments = listOf("20.00" to 12, "20.00" to 26, "20.00" to 40, "15.00" to 54, "15.00" to 68)
        ),
        debt(name, BORROWED, "24.00", daysAgo = 10, taxi),
        debt(name, LENT, "40.00", daysAgo = 120, books, payments = listOf("40.00" to 96))
    )

    private val withSam = debtsWithSam("Sam", "Concert tickets", "Lunch", "Taxi home", "Books")
    private val withSami = debtsWithSam("سامي", "تذاكر الحفلة", "غداء", "تاكسي إلى البيت", "كتب")

    private fun list(debts: List<PersonDebtWithPayments>): PersonDebtsUiState {
        val rows = debts.byPerson().map { person ->
            PersonRow(
                person = person,
                total = DebtTotal.of(person.open, currencies),
                unit = currencies.associateBy { it.code }.unitOf(person.debts.first().debt.currency),
                isOverdue = person.open.any { it.isOverdue(NOW) }
            )
        }
        return PersonDebtsUiState(
            open = rows.filter { it.person.open.isNotEmpty() },
            settled = rows.filter { it.person.open.isEmpty() },
            total = DebtTotal.inDefaultCurrency(debts, currencies),
            isLoading = false
        )
    }

    /** In the order the app puts them: overdue, then by due date, then the newest. */
    val list = list(
        listOf(
            debt("Maya", BORROWED, "300.00", daysAgo = 31, dueIn = 20),
            debt("Omar", LENT, "15.50", daysAgo = 32, "Lunch"),
            debt("Noor", LENT, "50.00", daysAgo = 33, currency = "EUR"),
            debt("Noor", LENT, "300", daysAgo = 34, currency = "PTS"),
            debt("Kim", LENT, "20.00", daysAgo = 35, "Cinema"),
            debt("Kim", BORROWED, "20.00", daysAgo = 36, "Pizza"),
            debt("Lena", LENT, "40.00", daysAgo = 90, payments = listOf("40.00" to 60)),
            debt("Ali", BORROWED, "12.00", daysAgo = 200, "Parking", payments = listOf("12.00" to 190))
        ).let { others -> withSam + others }
    )

    val listInArabic = list(
        withSami + listOf(
            debt("مايا", BORROWED, "300.00", daysAgo = 31, dueIn = 20),
            debt("Omar", LENT, "15.50", daysAgo = 32, "غداء"),
            debt("نور", LENT, "40.00", daysAgo = 90, payments = listOf("40.00" to 60))
        )
    )

    private fun page(name: String, debts: List<PersonDebtWithPayments>): PersonUiState {
        val person = debts.withPerson(name)!!
        return PersonUiState(
            name = name,
            person = person,
            total = DebtTotal.of(person.open, currencies),
            balances = person.open.openBalances(),
            units = units,
            withPhotos = setOf(debts.first().debt.id),
            now = NOW,
            isLoading = false
        )
    }

    val person = page("Sam", withSam)
    val personInArabic = page("سامي", withSami)

    val personOneDebt = page("Omar", listOf(debt("Omar", LENT, "15.50", daysAgo = 32, "Lunch")))

    val personSeveralCurrencies = page(
        "Noor",
        listOf(
            debt("Noor", LENT, "50.00", daysAgo = 33, "Hotel in Lisbon", currency = "EUR"),
            debt("Noor", BORROWED, "18.00", daysAgo = 20, "Museum"),
            debt("Noor", LENT, "300", daysAgo = 34, "Garden help", currency = "PTS")
        )
    )

    val personSettled = page("Lena", listOf(debt("Lena", LENT, "40.00", daysAgo = 90, "Books", payments = listOf("40.00" to 60))))

    /** The last debt was deleted while the page was open. */
    val personGone = PersonUiState(name = "Omar", isLoading = false)

    val rename = RenameForm("Samuel")
    val renameWrong = RenameForm("", error = uiText(R.string.error_person_required))
    val renameJoins = RenameForm("samuel", joinsWith = "Samuel")

    private fun payment(debts: List<PersonDebtWithPayments>, name: String = "Sam") = PersonPaymentUiState(
        name = name,
        debts = debts.withPerson(name)!!.open,
        balances = debts.openBalances(),
        units = units,
        wallets = SampleData.wallets,
        date = NOW,
        isLoading = false
    )

    val payment = payment(withSam).copy(typedAmount = "100")
    val paymentInArabic = payment(withSami, "سامي").copy(typedAmount = "100")

    val paymentTooLarge = payment(withSam).let {
        it.copy(typedAmount = "250", amountError = uiText(R.string.error_person_payment_too_large, UiText.Money(BigDecimal("200.50"), it.unit)))
    }

    val settleUp = payment(withSam).copy(settlesUp = true)
    val settleUpInArabic = payment(withSami, "سامي").copy(settlesUp = true)

    /** Two currencies to choose from, and in the chosen one both owe the same. */
    val settleUpEven = payment(
        listOf(
            debt("Kim", LENT, "20.00", daysAgo = 35, "Cinema"),
            debt("Kim", BORROWED, "20.00", daysAgo = 36, "Pizza"),
            debt("Kim", LENT, "60.00", daysAgo = 12, "Train", currency = "EUR"),
            debt("Kim", BORROWED, "95.50", daysAgo = 14, "Hotel", currency = "EUR")
        ),
        name = "Kim"
    ).copy(settlesUp = true, chosenSide = PaymentSide("USD", LENT))

    private fun statement(page: PersonUiState) =
        StatementUiState(name = page.name, person = page.person, units = units, now = NOW, isLoading = false)

    val statement = statement(person)
    val statementInArabic = statement(personInArabic)
    val statementSettled = statement(personSettled)
    val statementSeveralCurrencies = statement(personSeveralCurrencies)
}
