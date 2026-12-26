package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.importing.CategoryMatcher
import com.youssefsolh.personalwallet.domain.importing.FileCategory
import com.youssefsolh.personalwallet.domain.importing.fold
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType

/**
 * Suggests the category of a line that is missing: the one that the file names, if the app has it, or the one that was used for
 * the same name before. A statement never adds a category.
 */
internal class StatementCategories(
    categories: List<Category>,
    names: BuiltInCategoryNames,
    /** Earlier entries, each description once. */
    private val history: List<PastEntry>,
    private val lines: List<BankLine>
) {
    private val matcher = CategoryMatcher(categories, names.get())
    private val evidence = TextEvidence(lines)
    private val past = history.filter { it.categoryId in matcher.categories && it.categoryIds.size == 1 }
        .map { entry -> Past(entry, entry.description.fold(), evidence.Own(entry.description)) }
    private val same = past.groupBy { it.entry.type to it.text }

    private class Past(val entry: PastEntry, val text: String, val words: TextEvidence.Own)

    fun of(line: BankLine, inFile: FileCategory?): String {
        val type = if (line.change.signum() > 0) TransactionType.INCOME else TransactionType.EXPENSE
        inFile?.let { matcher.find(it, type) }?.let { return it.id }
        val bank = TextEvidence.Bank(line)
        same[type to bank.text]?.takeIf { bank.text.isNotEmpty() }?.maxBy { it.entry.timestamp }?.let { return it.entry.categoryId }
        if (past.size.toLong() * lines.size <= MOST_COMPARISONS) {
            // The longest name says most: "Shell shop" before "Shell"
            past.filter { it.entry.type == type && it.words.isIn(bank) }.maxWithOrNull(compareBy({ it.text.length }, { it.entry.timestamp }))
                ?.let { return it.entry.categoryId }
        }
        return if (type == TransactionType.INCOME && isRefund(line, bank)) REFUND else DefaultCategories.otherFor(type)
    }

    /** The same shop has taken just this amount before. */
    private fun isRefund(line: BankLine, bank: TextEvidence.Bank): Boolean = REFUND in matcher.categories && bank.text.isNotEmpty() &&
        spent[line.change.stripTrailingZeros()].orEmpty().any { it.day <= line.day && it.text.fold() == bank.text }

    private val spent = lines.filter { it.change.signum() < 0 }.groupBy { it.change.negate().stripTrailingZeros() }

    private companion object {
        const val REFUND = "income_refund"

        /** Some thousand descriptions with a statement of some thousand lines. */
        const val MOST_COMPARISONS = 5_000_000L
    }
}
