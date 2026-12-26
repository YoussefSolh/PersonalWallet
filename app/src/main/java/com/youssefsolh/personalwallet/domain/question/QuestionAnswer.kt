package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.usecase.BiggestEntry
import com.youssefsolh.personalwallet.domain.util.OpenBalance
import java.math.BigDecimal

/** The answer to a [Question], from the same sums as the lists and the reports. */
sealed interface QuestionAnswer {

    /** What was spent or received in all, and in how many entries. */
    data class Total(
        val amount: BigDecimal,
        val unit: MoneyUnit,
        val count: Int,
        /** The currencies that are missing, because they have no exchange rate. */
        val withoutRate: List<String> = emptyList()
    ) : QuestionAnswer

    data class Average(
        /** Null when there is nothing to divide. */
        val amount: BigDecimal?,
        val total: Total,
        /** The days that were counted, up to today. */
        val period: QuestionPeriod?
    ) : QuestionAnswer

    data class Biggest(val entry: BiggestEntry?, val withoutRate: List<String> = emptyList()) : QuestionAnswer

    data class Balance(
        val amount: BigDecimal,
        val unit: MoneyUnit,
        /** For all wallets: the names of those without an exchange rate, and of those the user leaves out of the total. */
        val withoutRate: List<String> = emptyList(),
        val notCounted: List<String> = emptyList()
    ) : QuestionAnswer

    /** What is open with a person, in each currency. */
    data class OpenWithPerson(val balances: List<OpenBalance>, val units: Map<String, MoneyUnit>) : QuestionAnswer

    /** Empty when there is no such budget. There can be one for the week and one for the month. */
    data class BudgetsLeft(val budgets: List<BudgetStatus>, val unit: MoneyUnit, val withoutRate: List<String> = emptyList()) : QuestionAnswer

    data class Comparison(
        val later: Total,
        val earlier: Total,
        /** The same number of days of both, when the later one still goes on. */
        val laterSoFar: Total? = null,
        val earlierSoFar: Total? = null
    ) : QuestionAnswer
}
