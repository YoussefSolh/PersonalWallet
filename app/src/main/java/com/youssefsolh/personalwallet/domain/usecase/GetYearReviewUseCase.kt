package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CategorySpending
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.ReportBucket
import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withoutThoseOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

/** One of the largest categories of a year. */
data class YearCategory(
    val categoryId: String,
    /** Null when it no longer exists. */
    val category: Category?,
    val amount: BigDecimal,
    /** How much more than the year before, 0.1 for a tenth, or less than zero. Null when there is nothing fair to compare with. */
    val change: Double?
)

/** What was paid for subscriptions. It is found by what entries and rules share, so it is only about right. */
data class YearSubscriptions(val count: Int, val amount: BigDecimal)

/** A look back at a year. Whatever would say nothing, because there is too little to say it about, is null or empty. */
data class YearReview(
    val year: Int,
    val start: Long,
    val end: Long,
    /** False in December, when some days are still to come. */
    val isOver: Boolean,
    val currencyCode: String,
    val unit: MoneyUnit,
    val income: BigDecimal,
    val expense: BigDecimal,
    /** The month with the most spending, when there were others. */
    val topMonth: ReportBucket? = null,
    val categories: List<YearCategory> = emptyList(),
    val biggest: BiggestEntry? = null,
    /** What went into savings goals, less what was taken out again. */
    val putAside: BigDecimal? = null,
    val subscriptions: YearSubscriptions? = null,
    /** Days without spending, of all that were counted. */
    val quietDays: Int? = null,
    val countedDays: Int = 0,
    val hasConvertedAmounts: Boolean = false,
    val withoutRate: List<String> = emptyList()
) {
    val net: BigDecimal get() = income - expense

    companion object {
        /** From December on the year that is ending can be looked back at, and before that every one that is over. */
        fun isReady(yearStart: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
            val then = Calendar.getInstance(zone).apply { timeInMillis = yearStart }
            val today = Calendar.getInstance(zone).apply { timeInMillis = now }
            val years = today.get(Calendar.YEAR) - then.get(Calendar.YEAR)
            return years > 0 || years == 0 && today.get(Calendar.MONTH) == Calendar.DECEMBER
        }
    }
}

/** Looks back at a year with the numbers of its report. */
class GetYearReviewUseCase @Inject constructor(
    private val getReport: GetReportUseCase,
    private val reportAmounts: ReportAmounts,
    private val findBiggest: FindBiggestEntryUseCase,
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val currencyRepository: CurrencyRepository,
    private val recurringRepository: RecurringTransactionRepository,
    // Tests can do without one, because they have no screen that would stand still
    @Background private val background: CoroutineDispatcher = Dispatchers.Unconfined
) {
    /** Null when nothing was noted in that year. [moment] is any moment of it. */
    suspend operator fun invoke(moment: Long, now: Long): Result<YearReview?> = withContext(background) { resultOf { review(moment, now) } }

    private suspend fun review(moment: Long, now: Long): YearReview? {
        val range = ReportBuckets.unitContaining(moment, ReportGranularity.YEAR)
        val report = getReport(range.start, range.end).getOrThrow()
        if (report.transactionCount == 0) return null
        val isOver = range.end < now
        val until = if (isOver) range.end else LocalDays.end(LocalDays.number(now))
        val spendingMonths = report.buckets.count { it.expense.signum() > 0 }
        val expenses = TransactionFilter(type = TransactionType.EXPENSE, start = range.start, end = range.end, onlyInReports = true)
        val counted = countedDays(range, until)
        return YearReview(
            year = Calendar.getInstance().apply { timeInMillis = range.start }.get(Calendar.YEAR),
            start = range.start,
            end = range.end,
            isOver = isOver,
            currencyCode = report.currencyCode,
            unit = report.unit,
            income = report.totalIncome,
            expense = report.totalExpense,
            topMonth = report.buckets.maxByOrNull { it.expense }.takeIf { spendingMonths > 1 },
            categories = categories(report.categories, range, until),
            biggest = findBiggest(expenses).entry,
            putAside = putAside(range).takeIf { it.signum() > 0 },
            subscriptions = subscriptions(expenses, range),
            quietDays = counted?.let { days -> quietDays(days) },
            countedDays = counted?.let { (it.last - it.first + 1).toInt() } ?: 0,
            hasConvertedAmounts = report.hasConvertedAmounts,
            withoutRate = report.withoutRate
        )
    }

    /** With what each was in the same days of the year before, if the user had noted that year from its beginning. */
    private suspend fun categories(all: List<CategorySpending>, range: ReportBuckets.Range, until: Long): List<YearCategory> {
        val top = all.filter { it.totalAmount.signum() > 0 }.take(MOST_CATEGORIES)
        val previous = ReportBuckets.unitContaining(range.start - 1, ReportGranularity.YEAR)
        val earlierUntil = if (until == range.end) previous.end else yearBefore(until)
        val first = reportAmounts.load(previous.start, previous.end).rows.minOfOrNull { it.transaction.timestamp }
        val isFair = first != null && LocalDays.number(first) - LocalDays.number(previous.start) < DAYS_TO_BEGIN
        val now = if (!isFair) emptyMap() else amountsOf(range.start, until)
        val before = if (!isFair) emptyMap() else amountsOf(previous.start, earlierUntil)
        return top.map { spending ->
            val earlier = before[spending.categoryId]
            YearCategory(
                spending.categoryId, spending.category, spending.totalAmount,
                change = if (earlier == null || earlier.signum() <= 0) null else ((now[spending.categoryId] ?: BigDecimal.ZERO) - earlier).toDouble() / earlier.toDouble()
            )
        }
    }

    private suspend fun amountsOf(start: Long, end: Long): Map<String, BigDecimal> =
        getReport(start, end).getOrThrow().categories.associate { it.categoryId to it.totalAmount }

    private fun yearBefore(moment: Long): Long {
        val day = Calendar.getInstance().apply {
            timeInMillis = moment
            add(Calendar.YEAR, -1)
        }
        return LocalDays.end(LocalDays.number(day.timeInMillis))
    }

    private suspend fun putAside(range: ReportBuckets.Range): BigDecimal {
        val wallets = walletRepository.getAllWallets().first().associateBy { it.id }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val default = currencies.values.firstOrNull { it.isDefault } ?: return BigDecimal.ZERO
        var sum = BigDecimal.ZERO
        for (transfer in transactionRepository.search(TransactionFilter(type = TransactionType.TRANSFER, start = range.start, end = range.end)).first()) {
            val from = wallets[transfer.fromWalletId]?.takeIf { it.isGoal }
            val to = wallets[transfer.toWalletId]?.takeIf { it.isGoal }
            // From one goal to another nothing was put aside
            if (from != null && to != null) continue
            to?.let { goal -> currencies[goal.currency]?.convert(transfer.destinationAmount ?: transfer.amount, default)?.let { sum += it } }
            from?.let { goal -> currencies[goal.currency]?.convert(transfer.amount, default)?.let { sum -= it } }
        }
        return sum
    }

    private suspend fun subscriptions(expenses: TransactionFilter, range: ReportBuckets.Range): YearSubscriptions? {
        val rules = recurringRepository.getAll().first().filter { it.isSubscription }.ifEmpty { return null }
        val wallets = walletRepository.getAllWallets().first().associate { it.id to it.currency }
        val currencies = currencyRepository.getAllCurrencies().first().associateBy { it.code }
        val default = currencies.values.firstOrNull { it.isDefault } ?: return null
        val all = transactionRepository.search(expenses).first()
        var sum = BigDecimal.ZERO
        var left = all
        val used = rules.filter { rule ->
            // Two rules can look alike. Nothing is counted for both
            val others = left.withoutThoseOf(listOf(rule), since = range.start)
            val own = left - others.toSet()
            left = others
            own.forEach { sum += currencies[wallets[it.fromWalletId] ?: it.originalCurrency]?.convert(it.amount, default) ?: BigDecimal.ZERO }
            own.isNotEmpty()
        }
        return YearSubscriptions(used.size, sum).takeIf { used.isNotEmpty() && sum.signum() > 0 }
    }

    /** From the first entry on, or from the first day of the year when there are older ones. Null when that is no month yet. */
    private suspend fun countedDays(range: ReportBuckets.Range, until: Long): LongRange? {
        val inYear = transactionRepository.amounts(TransactionFilter(start = range.start, end = range.end)).first().minOf { it.timestamp }
        val hasOlder = transactionRepository.search(TransactionFilter(end = range.start - 1), limit = 1).first().isNotEmpty()
        val first = LocalDays.number(if (hasOlder) range.start else inYear)
        return (first..LocalDays.number(until)).takeIf { it.last - it.first + 1 >= FEWEST_DAYS }
    }

    private suspend fun quietDays(days: LongRange): Int {
        val withSpending = reportAmounts.load(LocalDays.start(days.first), LocalDays.end(days.last)).rows
            .filter { it.transaction.type == TransactionType.EXPENSE }.map { LocalDays.number(it.transaction.timestamp) }.toSet()
        return (days.last - days.first + 1).toInt() - withSpending.size
    }

    private companion object {
        const val MOST_CATEGORIES = 3

        /** Whoever has noted something in the first month has probably noted the whole year. */
        const val DAYS_TO_BEGIN = 31
        const val FEWEST_DAYS = 31
    }
}
