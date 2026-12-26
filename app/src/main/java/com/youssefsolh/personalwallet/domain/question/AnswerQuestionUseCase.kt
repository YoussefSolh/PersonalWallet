package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.FindBiggestEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.domain.usecase.SumTransactionsUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.domain.util.openBalances
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.tagNamed
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

/** Which entries a question is about. The list behind an answer has to narrow itself to just the same. */
fun Question.toFilter(period: QuestionPeriod?, categories: List<Category>, tagSpellings: Set<String> = emptySet(), zone: TimeZone = TimeZone.getDefault()) =
    TransactionFilter(
        text = text.orEmpty(),
        type = type,
        walletId = walletId,
        categoryIds = categoryId?.let { CategoryTree(categories).withChildren(it) }.orEmpty(),
        tagSpellings = tag?.let { tagSpellings + it }.orEmpty(),
        debitCardId = debitCardId,
        start = period?.let { LocalDays.start(it.first, zone) },
        end = period?.let { LocalDays.end(it.last, zone) },
        onlyInReports = countsAsReports
    )

/** Spending and income are those of the reports. A question about "transactions" means all there are. */
val Question.countsAsReports: Boolean get() = type != null

/** Answers a question with the sums that lists, reports, budgets and Home show, so that all of them agree. */
class AnswerQuestionUseCase @Inject constructor(
    private val sumTransactions: SumTransactionsUseCase,
    private val findBiggest: FindBiggestEntryUseCase,
    private val getBudgets: GetBudgetStatusUseCase,
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val categoryRepository: CategoryRepository,
    private val tagRepository: TagRepository,
    private val debtRepository: PersonDebtRepository,
    // Tests can do without one, because they have no screen that would stand still
    @Background private val background: CoroutineDispatcher = Dispatchers.Unconfined
) {
    suspend operator fun invoke(question: Question, now: Long): Result<QuestionAnswer> = withContext(background) {
        resultOf {
            val today = LocalDays.number(now)
            when (question.kind) {
                QuestionKind.SUM, QuestionKind.COUNT -> total(question, question.period)
                QuestionKind.AVERAGE -> average(question, today)
                QuestionKind.BIGGEST -> findBiggest(filterFor(question, question.period)).let { QuestionAnswer.Biggest(it.entry, it.withoutRate) }
                QuestionKind.BALANCE -> if (question.person != null) openWith(question.person) else balance(question)
                QuestionKind.BUDGET_LEFT -> budgets(question, now)
                QuestionKind.COMPARE -> compare(question, today)
            }
        }
    }

    private suspend fun filterFor(question: Question, period: QuestionPeriod?): TransactionFilter {
        val categories = if (question.categoryId == null) emptyList() else categoryRepository.getAllCategoriesIncludingDeleted().first()
        val spellings = question.tag?.let { tag -> tagRepository.observeTags().first().tagNamed(tag)?.spellings }.orEmpty()
        return question.toFilter(period, categories, spellings)
    }

    private suspend fun total(question: Question, period: QuestionPeriod?): QuestionAnswer.Total {
        val sums = sumTransactions(filterFor(question, period)).first()
        val amount = if (question.type == TransactionType.INCOME) sums.moneyIn else sums.moneyOut
        return QuestionAnswer.Total(amount, sums.unit, sums.count, sums.withoutRate)
    }

    /** Counts the days until today, and none before the first entry: "per month" is about the months the user has noted. */
    private suspend fun average(question: Question, today: Long): QuestionAnswer.Average {
        val asked = question.period?.let { if (it.last > today) it.copy(last = maxOf(today, it.first)) else it }
        val total = total(question, asked ?: QuestionPeriod(0, today))
        val step = question.per ?: AverageStep.MONTH
        if (total.count == 0) return QuestionAnswer.Average(null, total, asked)
        if (step == AverageStep.ENTRY) {
            return QuestionAnswer.Average(total.amount.divide(total.count.toBigDecimal(), total.unit.decimals, RoundingMode.HALF_UP), total, asked)
        }
        // From when on the user has noted anything at all, not only this. The oldest one comes last
        val firstEver = transactionRepository.amounts(TransactionFilter(end = LocalDays.end(today))).first().minOfOrNull { it.timestamp }?.let { LocalDays.number(it) } ?: today
        val counted = QuestionPeriod(maxOf(asked?.first ?: firstEver, firstEver).coerceAtMost(asked?.last ?: today), asked?.last ?: today)
        val steps = stepsIn(counted, step).coerceAtLeast(BigDecimal.ONE)
        return QuestionAnswer.Average(total.amount.divide(steps, total.unit.decimals, RoundingMode.HALF_UP), total, counted)
    }

    private suspend fun balance(question: Question): QuestionAnswer.Balance {
        val wallets = walletRepository.getAllWallets().first()
        if (question.walletId != null) {
            val wallet = wallets.first { it.id == question.walletId }
            return QuestionAnswer.Balance(wallet.balance, wallet.unit)
        }
        val currencies = currencyRepository.getAllCurrencies().first()
        val default = currencies.firstOrNull { it.isDefault }
        val total = TotalBalance.of(wallets, currencies, default)
        return QuestionAnswer.Balance(
            amount = total.amount,
            unit = checkNotNull(default).unit,
            withoutRate = total.leftOut.map { it.name },
            notCounted = total.notCounted.map { it.name }
        )
    }

    private suspend fun openWith(person: String): QuestionAnswer.OpenWithPerson {
        val units = currencyRepository.getAllCurrencies().first().associate { it.code to it.unit }
        return QuestionAnswer.OpenWithPerson(debtRepository.getAll().first().withPerson(person)?.open.orEmpty().openBalances(), units)
    }

    private suspend fun budgets(question: Question, now: Long): QuestionAnswer.BudgetsLeft {
        val status = getBudgets(now).getOrThrow()
        val wanted = status.budgets.filter { if (question.categoryId == null) it.budget.isForAllSpending else it.budget.categoryId == question.categoryId }
        return QuestionAnswer.BudgetsLeft(wanted, status.unit, status.withoutRate.takeIf { wanted.isNotEmpty() }.orEmpty())
    }

    private suspend fun compare(question: Question, today: Long): QuestionAnswer.Comparison {
        val later = checkNotNull(question.period)
        val earlier = checkNotNull(question.comparedWith)
        val goesOn = today in later.first until later.last && later.unit != null && later.unit == earlier.unit
        val days = today - later.first
        return QuestionAnswer.Comparison(
            later = total(question, later),
            earlier = total(question, earlier),
            laterSoFar = if (goesOn) total(question, QuestionPeriod(later.first, today)) else null,
            // A shorter month ends before its same day has come
            earlierSoFar = if (goesOn) total(question, QuestionPeriod(earlier.first, minOf(earlier.first + days, earlier.last))) else null
        )
    }

    companion object {
        private const val DAYS_IN_WEEK = 7
        private const val SCALE = 10

        /** How many of these steps a period has. A month of which half has passed is half a month. */
        internal fun stepsIn(period: QuestionPeriod, step: AverageStep): BigDecimal {
            val days = period.last - period.first + 1
            return when (step) {
                AverageStep.DAY, AverageStep.ENTRY -> days.toBigDecimal()
                AverageStep.WEEK -> days.toBigDecimal().divide(DAYS_IN_WEEK.toBigDecimal(), SCALE, RoundingMode.HALF_UP)
                AverageStep.MONTH -> partsOf(period, Calendar.DAY_OF_MONTH, Calendar.MONTH)
                AverageStep.YEAR -> partsOf(period, Calendar.DAY_OF_YEAR, Calendar.YEAR)
            }
        }

        private fun partsOf(period: QuestionPeriod, dayField: Int, unit: Int): BigDecimal {
            val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            var first = period.first
            var sum = BigDecimal.ZERO
            while (first <= period.last) {
                calendar.timeInMillis = first * LocalDays.DAY_MILLIS
                val length = calendar.getActualMaximum(dayField)
                calendar.set(dayField, 1)
                calendar.add(unit, 1)
                val next = calendar.timeInMillis.floorDiv(LocalDays.DAY_MILLIS)
                val days = minOf(next - 1, period.last) - first + 1
                sum += days.toBigDecimal().divide(length.toBigDecimal(), SCALE, RoundingMode.HALF_UP)
                first = next
            }
            return sum
        }
    }
}
