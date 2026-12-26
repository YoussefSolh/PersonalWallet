package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.loans.LoanAnswer
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.domain.loans.LoanPlanner
import com.youssefsolh.personalwallet.domain.loans.LoanStanding
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.worth.Holding
import com.youssefsolh.personalwallet.domain.worth.WorthCalculator
import com.youssefsolh.personalwallet.domain.worth.WorthChange
import com.youssefsolh.personalwallet.domain.worth.WorthKind
import com.youssefsolh.personalwallet.domain.worth.WorthOverview
import com.youssefsolh.personalwallet.domain.worth.toHolding
import com.youssefsolh.personalwallet.presentation.loans.LoanFormUiState
import com.youssefsolh.personalwallet.presentation.loans.LoanPreview
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentUiState
import com.youssefsolh.personalwallet.presentation.loans.LoanUiState
import com.youssefsolh.personalwallet.presentation.loans.LoansUiState
import com.youssefsolh.personalwallet.presentation.worth.BelongingFormUiState
import com.youssefsolh.personalwallet.presentation.worth.BelongingUiState
import com.youssefsolh.personalwallet.presentation.worth.CurrencyChoice
import com.youssefsolh.personalwallet.presentation.worth.WorthUiState
import java.math.BigDecimal
import java.util.TimeZone

/** Loans, things and all of it together as of [SampleData.NOW], for the pictures. */
class LoanSamples(private val isArabic: Boolean = false) {

    private val today = LocalDays.number(SampleData.NOW, TimeZone.getTimeZone("UTC"))
    private fun name(english: String, arabic: String) = if (isArabic) arabic else english
    private val bank = SampleData.wallets.first { it.currency == "USD" }.let { if (isArabic) it.copy(name = "الحساب اليومي") else it }

    private fun overview(loan: Loan, payments: List<LoanPayment> = emptyList(), isPaidFromWallet: Boolean = true): LoanOverview {
        val item = LoanWithPayments(loan, payments)
        return LoanOverview(LoanStanding.of(item, null, 2), SampleData.usd.unit, bank.takeIf { isPaidFromWallet })
    }

    private val carLoan = Loan(
        id = "car", name = name("Car", "السيارة"), lender = name("City Bank", "بنك المدينة"), currency = "USD", borrowed = BigDecimal("15000.00"),
        owedAtStart = BigDecimal("11500.00"), startedOn = today - 70, firstDueDay = today - 62, kind = LoanKind.EQUAL_PAYMENTS,
        ratePerYear = BigDecimal("6.1"), payment = BigDecimal("350.37"), numberOfPayments = 36, walletId = bank.id, createdAt = 1, updatedAt = 1
    )

    private fun payment(id: String, day: Long, due: Long?, principal: String, interest: String = "0", extra: String = "0", isCorrection: Boolean = false) =
        LoanPayment(id, "car", day, due, BigDecimal(principal), BigDecimal(interest), BigDecimal(extra), isCorrection = isCorrection, createdAt = 1)

    /** What the app itself makes of a payment, so that no picture shows a number that it would not. */
    private fun regular(id: String, day: Long, before: List<LoanPayment>): LoanPayment {
        val split = LoanPlanner.split(carLoan.payment, LoanWithPayments(carLoan, before).owed, carLoan.ratePerYear, decimals = 2)
        return payment(id, day, day, split.principal.toPlainString(), split.interest.toPlainString())
    }

    val car = run {
        val first = listOf(regular("1", today - 62, emptyList()), payment("2", today - 45, null, "0", extra = "200.00"))
        overview(carLoan, first + regular("3", today - 31, first) + payment("4", today - 20, null, "-12.50", isCorrection = true))
    }

    private val sofa = overview(
        carLoan.copy(
            id = "sofa", name = name("Sofa", "الأريكة"), lender = "", borrowed = null, owedAtStart = BigDecimal("600.00"), kind = LoanKind.NO_INTEREST,
            ratePerYear = BigDecimal.ZERO, payment = BigDecimal("50.00"), numberOfPayments = null, firstDueDay = today - 2
        )
    )

    private val laptop = overview(
        carLoan.copy(id = "laptop", name = name("Laptop", "الحاسوب"), owedAtStart = BigDecimal("300.00")),
        listOf(payment("5", today - 10, null, "0", extra = "300.00"))
    )

    val list = LoansUiState(listOf(sofa, car, laptop), today, isLoading = false)
    val page = LoanUiState(loan = car, today = today)
    val pageWithMore = page.copy(extraEach = "50", extraOnce = "1000", effect = car.standing.effect(BigDecimal(50), BigDecimal(1000)))
    val new = LoanUiState(loan = overview(carLoan.copy(firstDueDay = today + 16)), today = today, offersThing = true)
    val withoutWallet = LoanUiState(
        loan = overview(
            carLoan.copy(walletId = null),
            listOf(regular("6", today - 62, emptyList()), payment("7", LoanPlanner.dueDay(carLoan.firstDueDay, 1), LoanPlanner.dueDay(carLoan.firstDueDay, 1), "0", isCorrection = true)),
            isPaidFromWallet = false
        ),
        today = today
    )
    val paidOff = LoanUiState(loan = laptop, today = today)

    private val currency = CurrencyChoice(currencies = listOf(SampleData.usd, SampleData.eur), code = "USD")

    val form: LoanFormUiState = LoanFormUiState(
        name = car.standing.loan.name, owed = "11500", payment = "350.37", count = "36", nextDue = today + 16, walletId = bank.id, wallets = listOf(bank),
        currency = currency, existingPayment = name("Car payment", "دفعة السيارة")
    ).let {
        val answer = LoanPlanner.terms(carLoan.owedAtStart, LoanKind.EQUAL_PAYMENTS, null, carLoan.payment, 36, decimals = 2)
        val terms = (answer as LoanAnswer.Terms).terms
        it.copy(preview = LoanPreview(terms, LoanPlanner.plan(carLoan.owedAtStart, terms, today + 16, 0, 2)))
    }

    val payment = checkNotNull(car.standing.next).let { next ->
        LoanPaymentUiState(
            loan = car, wallets = listOf(bank), walletId = bank.id, amount = next.total.toPlainString(), interest = next.interest.toPlainString(), day = today,
            dueDay = next.day, daysLeft = (next.day - today).toInt()
        )
    }

    private val necklace = BelongingWithValues(
        Belonging(
            "gold", name("Necklace", "قلادة"), BelongingKind.GOLD, "USD", note = name("In the safe", "في الخزنة"), quantity = BigDecimal("15.5"),
            unit = name("grams", "غرام"), createdAt = 1, updatedAt = 1
        ),
        listOf(BelongingValue("v1", "gold", today - 400, BigDecimal("1050.00")), BelongingValue("v2", "gold", today - 120, BigDecimal("1240.00")))
    )

    val belonging = BelongingUiState(item = necklace, unit = SampleData.usd.unit, today = today)
    val belongingForm = BelongingFormUiState(
        name = necklace.belonging.name, kind = BelongingKind.GOLD, value = "1240", quantity = "15.5", unitName = necklace.belonging.unit.orEmpty(), currency = currency
    )

    private fun holding(id: String, name: String, kind: WorthKind, amount: String, vararg changes: Pair<Int, String>, currency: String = "USD") =
        Holding(id, name, kind, currency, BigDecimal(amount), changes.map { (ago, change) -> WorthChange(today - ago, BigDecimal(change)) })

    val worth = WorthUiState(
        WorthOverview(
            WorthCalculator.of(
                listOf(
                    holding(
                        "bank", bank.name, WorthKind.WALLET, "3150.20", 400 to "2100", 330 to "-600", 250 to "900", 160 to "-700", 100 to "1200", 40 to "250.20"
                    ),
                    holding("trip", "🏖️ " + name("Holiday", "العطلة"), WorthKind.GOAL, "640.00", 200 to "300", 60 to "340"),
                    holding("visa", "Visa", WorthKind.CARD, "-420.75", 90 to "-420.75"),
                    holding("sam", name("Sam", "سامي"), WorthKind.LENT, "80.00", 30 to "80"),
                    holding("yen", name("Old account", "حساب قديم"), WorthKind.WALLET, "9000", 100 to "9000", currency = "XAU"),
                    car.standing.item.toHolding(),
                    necklace.toHolding(today)
                ),
                listOf(SampleData.usd, SampleData.eur), today
            ),
            notCounted = listOf(bank.copy(name = name("Shop", "المتجر")))
        )
    )
}
