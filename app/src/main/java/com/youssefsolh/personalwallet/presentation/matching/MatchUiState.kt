package com.youssefsolh.personalwallet.presentation.matching

import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.UnreadableRow
import com.youssefsolh.personalwallet.domain.matching.SettledStatement
import com.youssefsolh.personalwallet.domain.matching.Statement
import com.youssefsolh.personalwallet.domain.matching.StatementAnswers
import com.youssefsolh.personalwallet.domain.matching.StatementBalance
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.presentation.importing.ColumnsUiState
import com.youssefsolh.personalwallet.presentation.ui.common.UiText

enum class MatchStep {
    /** Choosing the file. */
    START,

    /** Telling what is in its columns. */
    COLUMNS,

    /** Choosing one of several accounts in it. */
    ACCOUNT,
    RESULT
}

enum class MatchWork { READING, SAVING }

data class MatchUiState(
    val step: MatchStep = MatchStep.START,
    val work: MatchWork? = null,
    /** From 0 to 1, or null when nobody knows. */
    val progress: Float? = null,
    /** Why the file could not be used. */
    val failure: UiText? = null,
    val message: UiText? = null,
    val wallet: Wallet? = null,
    val fileName: String = "",
    val currencies: List<Currency> = emptyList(),
    val columns: ColumnsUiState? = null,
    /** The accounts of the file with the number of their lines. */
    val accounts: Map<FileWallet, Int> = emptyMap(),
    /** None of them is the one of the last statement. */
    val isOtherAccount: Boolean = false,
    val result: MatchResult? = null,
    /** The user has said something that would be lost. */
    val hasAnswers: Boolean = false,
    /** Everything is saved, and the page can close. */
    val isSaved: Boolean = false
) {
    /** Whether going back means one step back, and not out of the page. */
    val isUnderway: Boolean get() = step != MatchStep.START || work == MatchWork.SAVING
}

/** A statement with what the user has said about it so far. */
data class MatchResult(
    val statement: Statement,
    val answers: StatementAnswers = StatementAnswers(),
    val unreadable: List<UnreadableRow> = emptyList(),
    val unreadableCount: Int = 0,
    /** Lines of this account that are in other currencies, by their codes. A wallet has one currency, so they are left out. */
    val otherCurrencies: Map<String, Int> = emptyMap()
) {
    val settled = SettledStatement(statement.match, answers, statement.suggestions, statement.namedWallets.keys)

    val balance = StatementBalance.of(
        settled, statement.balanceAtEnd, statement.lastDay, statement.statedBalance, answers.bank, statement.wallet.unit.decimals, statement.wallet.isCard
    )

    val answeredCount: Int = statement.match.unclear.size - settled.open.size

    /** Until when the wallet would be checked. Null when that is no question, because it is checked that far already. */
    val checkedDay: Long? = statement.newCheckedDay()

    /** Without another word it counts as checked once everything is answered and the balances don't speak against it. */
    val isChecked: Boolean = checkedDay != null && settled.isComplete &&
        (answers.isChecked ?: (otherCurrencies.isEmpty() && (balance.bank == null || balance.isEqual || balance.isExplained)))

    val canBeSaved: Boolean get() = settled.hasNews || isChecked
}
