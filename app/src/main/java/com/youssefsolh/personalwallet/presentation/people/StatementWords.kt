package com.youssefsolh.personalwallet.presentation.people

import android.content.Context
import android.view.View
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.LEFT_TO_RIGHT_MARK
import com.youssefsolh.personalwallet.domain.util.OpenBalance
import com.youssefsolh.personalwallet.domain.util.RIGHT_TO_LEFT_MARK
import com.youssefsolh.personalwallet.domain.util.Statement
import com.youssefsolh.personalwallet.domain.util.StatementDebt
import com.youssefsolh.personalwallet.domain.util.StatementPart
import com.youssefsolh.personalwallet.domain.util.isRightToLeft
import com.youssefsolh.personalwallet.domain.util.withMarksForIsolates
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import java.math.BigDecimal

/** One line of a statement. The text and the picture are made of the same lines, so they say the same. */
data class StatementLine(val kind: Kind, val text: String, val amount: String? = null) {
    enum class Kind {
        /** Who it is about, and the day it was made. */
        NAME, DATE,

        /** What is open all in all. */
        TOTAL,

        /** Explains the total above it. */
        NOTE,

        /** What was lent, or what was borrowed. */
        HEADING,
        DEBT,

        /** Belongs to the debt above it, or sums up those that are not listed. */
        DETAIL,

        /** What is left of the debt after its payments. */
        RESULT
    }
}

/**
 * Puts a [Statement] into words, in the language of the app. Somebody else reads it, so it says
 * neither "you" nor "I".
 */
class StatementWords(private val context: Context, private val units: Map<String, MoneyUnit>) {

    val isRightToLeft: Boolean = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    fun linesOf(statement: Statement): List<StatementLine> = buildList {
        val name = isolated(statement.person)
        add(StatementLine(StatementLine.Kind.NAME, name))
        add(StatementLine(StatementLine.Kind.DATE, text(R.string.statement_as_of, formatDate(statement.date))))
        if (statement.open.isEmpty()) add(StatementLine(StatementLine.Kind.TOTAL, text(R.string.statement_nothing_open)))
        statement.open.forEach { addTotal(it, name) }
        addPart(R.string.statement_lent, statement.lent, name)
        addPart(R.string.statement_borrowed, statement.borrowed, name)
    }.map { StatementLine(it.kind, readable(it.text), it.amount?.let(::readable)) }

    private fun MutableList<StatementLine>.addTotal(balance: OpenBalance, name: String) {
        val difference = balance.difference
        if (difference.signum() == 0) {
            add(StatementLine(StatementLine.Kind.TOTAL, text(R.string.statement_even)))
            return
        }
        val label = if (difference.signum() > 0) R.string.statement_total_lent else R.string.statement_total_borrowed
        add(StatementLine(StatementLine.Kind.TOTAL, text(label, name), money(difference.abs(), balance.currency)))
        if (balance.isBothWays) {
            val more = money(balance.owedToUser.max(balance.owedByUser), balance.currency)
            val less = money(balance.owedToUser.min(balance.owedByUser), balance.currency)
            add(StatementLine(StatementLine.Kind.NOTE, text(R.string.statement_difference, more, less)))
        }
    }

    private fun MutableList<StatementLine>.addPart(@StringRes heading: Int, part: StatementPart, name: String) {
        if (part.isEmpty) return
        add(StatementLine(StatementLine.Kind.HEADING, text(heading, name)))
        if (part.earlierSettled > 0) {
            add(StatementLine(StatementLine.Kind.DETAIL, plural(R.plurals.statement_earlier_settled, part.earlierSettled)))
        }
        part.earlierOpen.forEach {
            add(StatementLine(StatementLine.Kind.DETAIL, plural(R.plurals.statement_earlier_open, it.count), money(it.open, it.currency)))
        }
        part.debts.forEach { addDebt(it) }
    }

    private fun MutableList<StatementLine>.addDebt(debt: StatementDebt) {
        val date = formatDate(debt.date)
        val what = if (debt.description.isEmpty()) date else text(R.string.statement_day_and_description, date, isolated(debt.description))
        add(StatementLine(StatementLine.Kind.DEBT, what, money(debt.amount, debt.currency)))
        debt.dueDate?.let { add(StatementLine(StatementLine.Kind.DETAIL, text(R.string.debt_due_on, formatDate(it)))) }
        if (debt.earlierPayments > 0) {
            val payments = plural(R.plurals.person_earlier_payments, debt.earlierPayments)
            add(StatementLine(StatementLine.Kind.DETAIL, payments, money(debt.earlierPaid, debt.currency)))
        }
        debt.payments.forEach {
            val paid = text(R.string.statement_paid_back, formatDate(it.date))
            add(StatementLine(StatementLine.Kind.DETAIL, paid, money(it.amount, debt.currency)))
        }
        if (debt.isSettled) {
            add(StatementLine(StatementLine.Kind.RESULT, text(R.string.debt_settled)))
        } else if (debt.payments.isNotEmpty()) {
            add(StatementLine(StatementLine.Kind.RESULT, text(R.string.statement_open), money(debt.open, debt.currency)))
        }
    }

    /** The lines as a message. */
    fun textOf(lines: List<StatementLine>): String = buildString {
        lines.forEachIndexed { index, line ->
            if (index > 0) append('\n')
            val startsPart = line.kind == StatementLine.Kind.HEADING ||
                line.kind == StatementLine.Kind.TOTAL && lines[index - 1].kind == StatementLine.Kind.DATE
            if (startsPart) append('\n')
            val content = if (line.amount == null) line.text else text(R.string.people_label_and_amount, line.text, line.amount)
            append(directed(indentOf(line.kind) + content))
        }
    }

    private fun indentOf(kind: StatementLine.Kind): String = when (kind) {
        StatementLine.Kind.DEBT -> "• "
        StatementLine.Kind.DETAIL, StatementLine.Kind.RESULT -> "   "
        else -> ""
    }

    /**
     * A messenger takes the direction of a line from its first letter, which can be one of a name or
     * of a currency in another script. So the line begins with a mark that can't be seen, unless the
     * whole line runs from left to right anyway.
     */
    private fun directed(line: String): String = when {
        isRightToLeft -> RIGHT_TO_LEFT_MARK + line
        line.any { it.isRightToLeft() } -> LEFT_TO_RIGHT_MARK + line
        else -> line
    }

    /** For whatever app it is read in. */
    private fun readable(text: String): String = text.withMarksForIsolates(isRightToLeft)

    /** What the user has written keeps its own direction, and the words around it keep theirs. */
    private fun isolated(written: String): String =
        if (isRightToLeft || written.any { it.isRightToLeft() }) ownDirection(written) else written

    /** Somebody else has to read the amount, so it is there also while the user hides all amounts on this phone. */
    private fun money(amount: BigDecimal, currency: String): String =
        formatOpenly(amount, units[currency] ?: MoneyUnit.ofCode(currency))

    private fun text(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun plural(@PluralsRes id: Int, count: Int): String = context.resources.getQuantityString(id, count, count)
}
