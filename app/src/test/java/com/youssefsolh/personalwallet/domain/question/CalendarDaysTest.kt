package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import org.junit.Test
import java.time.LocalDate
import java.util.Calendar
import java.util.TimeZone

class CalendarDaysTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private fun on(text: String, monthStartDay: Int = 1) =
        CalendarDays(day(text) * LocalDays.DAY_MILLIS, utc, Periods(monthStartDay, utc, Calendar.MONDAY))

    private fun QuestionPeriod.text() = "${LocalDate.ofEpochDay(first)}..${LocalDate.ofEpochDay(last)}"

    @Test
    fun `last months end today, also at the end of a month`() {
        assertThat(on("2026-03-31").last(1, ReportGranularity.MONTH).text()).isEqualTo("2026-03-01..2026-03-31")
        assertThat(on("2024-02-29").last(1, ReportGranularity.YEAR).text()).isEqualTo("2023-03-01..2024-02-29")
        assertThat(on("2026-03-18").last(7, ReportGranularity.DAY).text()).isEqualTo("2026-03-12..2026-03-18")
        assertThat(on("2026-03-18").last(2, ReportGranularity.WEEK).text()).isEqualTo("2026-03-05..2026-03-18")
    }

    @Test
    fun `a month by its name is that of the calendar, and this month is the user's`() {
        val calendar = on("2026-03-18", monthStartDay = 25)
        assertThat(calendar.named(NamedPeriod.THIS_MONTH).text()).isEqualTo("2026-02-25..2026-03-24")
        assertThat(calendar.month(2).text()).isEqualTo("2026-02-01..2026-02-28")
        assertThat(calendar.month(12).text()).isEqualTo("2025-12-01..2025-12-31")
        assertThat(calendar.before(calendar.month(3)).text()).isEqualTo("2026-02-01..2026-02-28")
        assertThat(calendar.before(calendar.named(NamedPeriod.THIS_MONTH)).text()).isEqualTo("2026-01-25..2026-02-24")
    }

    @Test
    fun `days of one's own are compared with as many before them`() {
        val calendar = on("2026-03-18")
        assertThat(calendar.before(QuestionPeriod(day("2026-03-01"), day("2026-03-10"))).text()).isEqualTo("2026-02-19..2026-02-28")
        assertThat(calendar.before(calendar.year(2026)).text()).isEqualTo("2025-01-01..2025-12-31")
    }

    @Test
    fun `half a month is half a step of a month`() {
        fun months(first: String, last: String) = AnswerQuestionUseCase.stepsIn(QuestionPeriod(day(first), day(last)), AverageStep.MONTH).toDouble()
        assertThat(months("2026-02-01", "2026-02-14")).isWithin(1e-6).of(0.5)
        assertThat(months("2026-01-01", "2026-12-31")).isWithin(1e-6).of(12.0)
        assertThat(AnswerQuestionUseCase.stepsIn(QuestionPeriod(day("2024-01-01"), day("2024-12-31")), AverageStep.YEAR).toDouble()).isWithin(1e-6).of(1.0)
    }

    @Test
    fun `another kind of question keeps what it has a place for`() {
        val calendar = on("2026-03-18")
        val sum = Question(QuestionKind.SUM, categoryId = "food", walletId = "cash", text = "bread", period = calendar.month(2))
        assertThat(sum.withKind(QuestionKind.BALANCE, calendar)).isEqualTo(Question(QuestionKind.BALANCE, type = null, walletId = "cash"))
        assertThat(sum.withKind(QuestionKind.BUDGET_LEFT, calendar)).isEqualTo(Question(QuestionKind.BUDGET_LEFT, type = null, categoryId = "food"))
        assertThat(sum.withKind(QuestionKind.AVERAGE, calendar)).isEqualTo(sum.copy(kind = QuestionKind.AVERAGE, per = AverageStep.MONTH))
        assertThat(sum.withKind(QuestionKind.COMPARE, calendar)).isEqualTo(sum.copy(kind = QuestionKind.COMPARE, comparedWith = calendar.month(1)))
        // A balance has no type, and "transactions" are of any
        assertThat(Question(QuestionKind.BALANCE, type = null).withKind(QuestionKind.SUM, calendar)).isEqualTo(Question(QuestionKind.SUM))
        assertThat(Question(QuestionKind.COUNT, type = null).withKind(QuestionKind.SUM, calendar)).isEqualTo(Question(QuestionKind.SUM))
        assertThat(Question(QuestionKind.COUNT, type = null).withKind(QuestionKind.BIGGEST, calendar)).isEqualTo(Question(QuestionKind.BIGGEST, type = null))
        assertThat(sum.withKind(QuestionKind.COMPARE, calendar).withPeriod(calendar.month(3), calendar).comparedWith).isEqualTo(calendar.month(2))
    }
}
