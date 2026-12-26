package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.util.ExpectedInterest
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.alerts.AlertsActions
import com.youssefsolh.personalwallet.presentation.alerts.AlertsContent
import com.youssefsolh.personalwallet.presentation.alerts.AlertsUiState
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanActions
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanContent
import com.youssefsolh.personalwallet.presentation.alerts.CardPlanUiState
import org.junit.Test
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** The list behind the bell, and the reminders of credit cards. */
class AlertPicturesTest : ScreenPictures() {

    private object Samples {
        val today = LocalDays.number(SampleData.NOW)
        val visa = CardSamples.open.card
        private val bank = visa.copy(kind = WalletKind.NORMAL, accountType = AccountType.BANK)
        val gold = visa.copy(id = "gold", name = "Gold", dueDay = null)

        private fun alert(key: String, daysAgo: Int, subject: Alert.Subject, isNew: Boolean = false) = Alert(key, today - daysAgo, subject, isNew)

        val alerts = AlertsUiState(
            alerts = listOf(
                alert(
                    "card", 0, isNew = true, subject = Alert.Subject.CardBill(
                        Reminder.CardBill(visa, BigDecimal("412.30"), today - 10, LocalDays.start(today + 6), daysLeft = 6)
                    )
                ),
                alert(
                    "budget", 0, isNew = true,
                    subject = Alert.Subject.Budget(checkNotNull(PlanningSampleData.budgets.overview).budgets.first(), SampleData.usd.unit)
                ),
                alert("bill", 1, Alert.Subject.Bill(HomeSamples.homeFull.upcoming.first())),
                alert(
                    "debt", 1, Alert.Subject.Debt(
                        PersonDebtWithPayments(
                            PersonDebt("d", "Ana", DebtDirection.LENT, BigDecimal("50"), "USD", date = SampleData.NOW, dueDate = SampleData.NOW), emptyList()
                        ),
                        SampleData.usd.unit, LocalDays.start(today - 1), daysLeft = -1
                    )
                ),
                alert("low", 0, Alert.Subject.LowBalance(bank.copy(name = "Everyday account", balance = BigDecimal("80.00"), lowBalance = BigDecimal("200")))),
                alert("short", 0, Alert.Subject.RunsShort(SoonSamples.account), isNew = true),
                alert("trial", 1, Alert.Subject.Trial(SoonSamples.trial, checkNotNull(SoonSamples.trial.trialEndsOn), SampleData.usd.unit)),
                alert("interest", 2, Alert.Subject.Interest(bank.copy(name = "Savings account", accountType = AccountType.SAVINGS_ACCOUNT), ExpectedInterest(today - 2, BigDecimal("24.66")))),
                alert("expiry", 2, Alert.Subject.CardExpiry(DebitCard("debit", "bank", "Visa Debit", expiry = 202604), isOver = false)),
                alert("backup", 4, Alert.Subject.Backup(BackupWarning.None))
            ),
            cardsWithoutDays = listOf(gold),
            today = SampleData.NOW,
            isLoading = false
        )
        val none = AlertsUiState(today = SampleData.NOW, isLoading = false, isAllowed = false, cardsWithoutDays = listOf(gold))

        val general = CardPlanUiState(plan = CardReminderPlan(), cardsWithOwn = listOf(visa to CardReminderPlan(kind = AlertKind.URGENT)))
        val own = CardPlanUiState(
            plan = CardReminderPlan(daysBefore = setOf(7, 1, 0), untilPaid = true, kind = AlertKind.URGENT), card = visa, isOwn = true, isAllowed = false
        )
    }

    @Composable
    private fun Alerts(state: AlertsUiState = Samples.alerts) = AlertsContent(state, AlertsActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1800dp")
    fun alerts() = capture("alerts") { Alerts() }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun alertsInArabic() = captureArabic("alerts") { Alerts() }

    @Test
    @Config(qualifiers = "+h4000dp")
    fun alertsInLargeText() = captureLargeText("alerts") { Alerts() }

    @Test
    fun alertsNone() = capture("alerts_none") { Alerts(Samples.none) }

    /** Without a notification, and still no good news. */
    @Test
    fun alertsNoneBelowZero() = capture("alerts_none_below_zero") { Alerts(Samples.none.copy(outlook = SoonSamples.belowZero.outlook)) }

    @Test
    fun alertsNoneAfterLongTime() = capture("alerts_none_unknown") { Alerts(Samples.none.copy(outlook = SoonSamples.unknown.outlook)) }

    @Composable
    private fun Plan(state: CardPlanUiState) = CardPlanContent(state, CardPlanActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1200dp")
    fun plan() = capture("card_plan") { Plan(Samples.general) }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun planInArabic() = captureArabic("card_plan") { Plan(Samples.general) }

    @Test
    @Config(qualifiers = "+h2400dp")
    fun planInLargeText() = captureLargeText("card_plan") { Plan(Samples.general) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun planOfOneCard() = capture("card_plan_own") { Plan(Samples.own) }
}
