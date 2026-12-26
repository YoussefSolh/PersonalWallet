package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.TransactionType

/** Kinds that look at entries: they have a type, a period and everything that entries can be told by. */
val QuestionKind.isAboutEntries: Boolean get() = this != QuestionKind.BALANCE && this != QuestionKind.BUDGET_LEFT

/** Only these can be about income, expenses and transfers at once. */
private val ANY_TYPE = setOf(QuestionKind.COUNT, QuestionKind.BIGGEST)

/** The same question about something else that can be known. What the new kind has no place for goes. */
fun Question.withKind(kind: QuestionKind, calendar: CalendarDays): Question = when (kind) {
    this.kind -> this
    QuestionKind.BALANCE -> Question(kind, type = null, walletId = walletId, person = person)
    QuestionKind.BUDGET_LEFT -> Question(kind, type = null, categoryId = categoryId)
    else -> {
        val wanted = period ?: calendar.named(NamedPeriod.THIS_MONTH).takeIf { kind == QuestionKind.COMPARE }
        copy(
            kind = kind,
            type = if (this.kind.isAboutEntries && kind in ANY_TYPE) type else type ?: TransactionType.EXPENSE,
            person = null,
            period = wanted,
            comparedWith = if (kind == QuestionKind.COMPARE) calendar.before(checkNotNull(wanted)) else null,
            per = if (kind == QuestionKind.AVERAGE) AverageStep.MONTH else null
        )
    }
}

/** Another period. A comparison goes on being one with the period before. */
fun Question.withPeriod(period: QuestionPeriod?, calendar: CalendarDays): Question =
    if (kind != QuestionKind.COMPARE) copy(period = period) else if (period == null) this else copy(period = period, comparedWith = calendar.before(period))
