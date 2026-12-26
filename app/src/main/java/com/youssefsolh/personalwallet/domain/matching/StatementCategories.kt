package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.importing.CategoryMatcher
import com.youssefsolh.personalwallet.domain.importing.FileCategory
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

/**
 * Suggests the category of a line that is missing: the one that the file names, if the app has it, or the one that was used for
 * the same name before. A statement never adds a category.
 */
internal class StatementCategories(
    categories: List<Category>,
    names: BuiltInCategoryNames,
    /** Earlier entries, each description once. */
    history: List<PastEntry>,
    lines: List<BankLine>,
    /** Called again and again while it is working, and may throw to stop. */
    private val onStep: () -> Unit = {}
) {
    private val matcher = CategoryMatcher(categories, names.get())
    private val evidence = TextEvidence(lines)
    private val past = history.filter { it.categoryId in matcher.categories && it.categoryIds.size == 1 }.map { entry ->
        onStep()
        Past(entry, TextEvidence.foldedStart(entry.description), evidence.Own(entry.description))
    }
    private val same = past.groupBy { it.entry.type to it.text }.mapValues { (_, alike) -> alike.maxBy { it.entry.timestamp } }

    /** The first day on which each amount was spent in each place. */
    private val spent = HashMap<Pair<BigDecimal, String>, Long>()

    /** Whether there is the time to look for a part of each text in all the others. */
    private val comparesWords: Boolean

    init {
        var letters = 0L
        for (line in lines) {
            onStep()
            val text = TextEvidence.foldedStart(line.text)
            letters += text.length
            if (line.change.signum() < 0) spent.merge(line.change.negate().stripTrailingZeros() to text, line.day, ::minOf)
        }
        comparesWords = letters * past.sumOf { it.text.length.toLong() } <= MOST_COMPARISONS
    }

    private class Past(val entry: PastEntry, val text: String, val words: TextEvidence.Own)

    fun of(line: BankLine, inFile: FileCategory?): String {
        onStep()
        val type = if (line.change.signum() > 0) TransactionType.INCOME else TransactionType.EXPENSE
        inFile?.let { matcher.find(it, type) }?.let { return it.id }
        val bank = TextEvidence.Bank(line)
        if (bank.text.isNotEmpty()) same[type to bank.text]?.let { return it.entry.categoryId }
        if (comparesWords) {
            // The longest name says most: "Shell shop" before "Shell"
            past.filter { it.entry.type == type && it.words.isIn(bank) }.maxWithOrNull(compareBy({ it.text.length }, { it.entry.timestamp }))
                ?.let { return it.entry.categoryId }
        }
        return if (type == TransactionType.INCOME && isRefund(line, bank)) REFUND else DefaultCategories.otherFor(type)
    }

    /** The same shop has taken just this amount before. */
    private fun isRefund(line: BankLine, bank: TextEvidence.Bank): Boolean = REFUND in matcher.categories && bank.text.isNotEmpty() &&
        spent[line.change.stripTrailingZeros() to bank.text].let { it != null && it <= line.day }

    private companion object {
        const val REFUND = "income_refund"

        /** In letters of both sides: some thousand descriptions with a statement of some thousand lines. */
        const val MOST_COMPARISONS = 3_000_000_000L
    }
}
