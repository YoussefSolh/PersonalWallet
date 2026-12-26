package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import java.math.BigDecimal
import kotlinx.serialization.Serializable

/** What a line that is added becomes. */
@Serializable
sealed interface LineTarget {
    /** Income or an expense, whichever the line is. */
    @Serializable
    data class Category(val categoryId: String) : LineTarget

    /** Money that went to another wallet of the user, or came from there. */
    @Serializable
    data class Transfer(val walletId: String) : LineTarget

    /** What another wallet has as income or as an expense becomes the transfer that it was. */
    @Serializable
    data class OtherHalf(val entryId: String) : LineTarget

    /** The line is a payment that the app was waiting for. It is answered where it is planned, so that nobody asks for it again. */
    @Serializable
    sealed interface Planned : LineTarget

    /** The next open date of a recurring transaction, of a bill or of a loan. */
    @Serializable
    data class RuleDate(val ruleId: String, val index: Int) : Planned

    /** What the user pays into a savings circle for a round, or the pot. */
    @Serializable
    data class CircleRound(val circleId: String, val round: Int, val isPot: Boolean) : Planned
}

/** What the user says about a line that is missing here. */
@Serializable
data class LineAnswer(
    /** Null as long as only the category was chosen. */
    val isAdded: Boolean? = null,
    val target: LineTarget? = null
)

/** Which lines and transactions of an [UnclearGroup] belong together: as many of the one as of the other. None means that nothing does. */
@Serializable
data class GroupAnswer(val lines: Set<Int> = emptySet(), val units: Set<String> = emptySet())

/** Everything the user has said about a statement. */
@Serializable
data class StatementAnswers(
    /** By the place of the line in the file. */
    val lines: Map<Int, LineAnswer> = emptyMap(),
    /** By [UnclearGroup.key]. When something here changes, the question is another one and is asked again. */
    val groups: Map<String, GroupAnswer> = emptyMap(),
    /** The balance of the bank as it was typed. */
    val bank: String = "",
    /** Whether to remember that the wallet was checked. Null for what the app suggests. */
    val isChecked: Boolean? = null
)

/** What a transaction here has to become, because the bank has another exchange rate. */
class Correction(val unit: OwnUnit, val line: BankLine)

/** A line to add, and what it becomes. */
class Addition(val line: BankLine, val target: LineTarget)

/** A [match] with the answers of the user: what will be done. */
class SettledStatement(
    private val match: StatementMatch,
    private val answers: StatementAnswers,
    private val suggestions: Map<Int, LineTarget>,
    /** Lines that the user has to look at for another reason than a [Doubt]. */
    private val unsure: Set<Int> = emptySet()
) {

    val found: List<FoundLine>
    val corrections: List<Correction>
    val missing: List<MissingLine>
    val onlyHere: List<OnlyHere>
    val beforeStart: List<BankLine>

    /** Questions that are still open. */
    val open: List<UnclearGroup>

    init {
        val found = match.found.toMutableList()
        val corrections = ArrayList<Correction>()
        val missing = match.missing.toMutableList()
        val onlyHere = match.onlyHere.toMutableList()
        val beforeStart = match.beforeStart.toMutableList()
        val open = ArrayList<UnclearGroup>()
        for (group in match.unclear) {
            val answer = answers.groups[group.key]
            if (answer == null) {
                open += group
                continue
            }
            val (lines, otherLines) = group.lines.partition { it.index in answer.lines }
            val (units, otherUnits) = group.units.partition { it.ids.first() in answer.units }
            lines.sortedBy { it.day }.zip(units.sortedBy { it.day }) { line, unit ->
                if (group.corrects) corrections += Correction(unit, line) else found += FoundLine(line, unit)
            }
            for (line in otherLines) {
                // No answer makes a line newer than the wallet
                if (match.isBeforeStart(line)) beforeStart += line else missing += MissingLine(line, match.doubts[line.index])
            }
            otherUnits.mapTo(onlyHere) { OnlyHere(it, isAtEdge = false) }
        }
        this.found = found
        this.corrections = corrections
        this.missing = missing.sortedWith(compareByDescending<MissingLine> { it.line.day }.thenBy { it.line.index })
        this.onlyHere = onlyHere.sortedByDescending { it.unit.day }
        this.beforeStart = beforeStart
        this.open = open
    }

    /** What a line becomes. A payment that is no longer open can't be answered, whatever was said before. */
    fun targetOf(line: BankLine): LineTarget = chosenPayment(line) ?: when (val chosen = answers.lines[line.index]?.target) {
        is LineTarget.Category, is LineTarget.Transfer -> chosen
        else -> suggestions.getValue(line.index).let { if (it is LineTarget.Planned || it is LineTarget.OtherHalf) freeOne(line, it) else it }
    }

    /** What the user has said that a line is, if that is still possible. */
    private fun chosenPayment(line: BankLine): LineTarget? {
        val chosen = answers.lines[line.index]?.target ?: return null
        return chosen.takeIf { it in possiblePayments(line) }
    }

    private fun possiblePayments(line: BankLine): List<LineTarget> {
        val doubt = match.doubts[line.index]
        return listOfNotNull(doubt?.answer) + (doubt as? Doubt.Planned)?.others.orEmpty().map { it.target }
    }

    /** The [suggested] one, unless the user has given it to another line. Then the one that is left over. */
    private fun freeOne(line: BankLine, suggested: LineTarget): LineTarget {
        val taken = match.doubts.keys.filter { it != line.index }.mapNotNullTo(HashSet()) { answers.lines[it]?.target }
        return (listOf(suggested) + possiblePayments(line)).firstOrNull { it !in taken }
            ?: LineTarget.Category(DefaultCategories.otherFor(if (line.change.signum() > 0) TransactionType.INCOME else TransactionType.EXPENSE))
    }

    /** What the app is sure about is chosen to be added. The user has to choose the rest. */
    fun isAdded(line: MissingLine): Boolean =
        answers.lines[line.line.index]?.isAdded ?: (line.doubt == null && line.line.index !in unsure)

    val additions: List<Addition> = missing.filter { isAdded(it) }.map { missing ->
        Addition(missing.line, targetOf(missing.line))
    }

    /** Everything that can be done has been decided: no question is open, and no line is left out that the user has said nothing about. */
    val isComplete: Boolean =
        open.isEmpty() && missing.all { it.doubt == Doubt.Pending || isAdded(it) || answers.lines[it.line.index]?.isAdded == false }

    /** Whether there is anything to save. */
    val hasNews: Boolean get() = found.isNotEmpty() || corrections.isNotEmpty() || additions.isNotEmpty()
}

/** The balance of the wallet at the end of a statement next to that of the bank. */
class StatementBalance(
    /** What is here on the last day, with everything that will be added. */
    val here: BigDecimal,
    /** Null when neither the file nor the user has said it. */
    val bank: BigDecimal?,
    /** What the transactions that the bank does not have come to. */
    private val onlyHere: BigDecimal
) {
    /** How much more the bank has than the wallet, below zero when it has less. */
    val difference: BigDecimal? get() = bank?.let { it - here }

    val isEqual: Boolean get() = difference?.signum() == 0

    /** The balances differ only by what the bank does not have, or not yet. */
    val isExplained: Boolean get() = !isEqual && difference?.compareTo(onlyHere.negate()) == 0

    companion object {
        /**
         * [atEnd] is the balance of the wallet on the last day as it is now. [stated] is that in the file. A [isCard] has what is
         * owed, which some banks write with a minus and others without.
         */
        fun of(settled: SettledStatement, atEnd: BigDecimal, lastDay: Long, stated: BigDecimal?, typed: String, decimals: Int, isCard: Boolean): StatementBalance {
            val zero = BigDecimal.ZERO
            var here = atEnd
            // Found on the statement, but dated later here
            settled.found.forEach { (line, unit) ->
                if (unit.day > lastDay && !line.isPending) here += unit.change
                if (unit.day <= lastDay && line.isPending) here -= unit.change
            }
            settled.corrections.forEach { here += if (it.unit.day > lastDay) it.line.change else it.line.change - it.unit.change }
            settled.additions.forEach { if (!it.line.isPending) here += it.line.change }
            val written = MoneyParser.parsePlainOrNull(typed, decimals, allowZero = true, allowNegative = true)
            val bank = when {
                written != null -> if (isCard) written.negate() else written
                stated == null || !isCard -> stated
                else -> listOf(stated, stated.negate()).minBy { (it - here).abs() }
            }
            return StatementBalance(here, bank, settled.onlyHere.fold(zero) { sum, it -> sum + it.unit.change })
        }
    }
}
