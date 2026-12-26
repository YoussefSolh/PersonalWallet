package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.ListedSharing
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.presentation.entry.FriendInput
import com.youssefsolh.personalwallet.presentation.entry.SharingInput
import com.youssefsolh.personalwallet.presentation.entry.SharingWay
import com.youssefsolh.personalwallet.presentation.entry.checkSharing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import java.math.BigDecimal

/** A dinner for four, on the form, in a list and by itself. */
object SharingSamples {

    private val friends = listOf(FriendInput("Maya"), FriendInput("Omar", shares = 2), FriendInput("Lena"))

    private fun form(sharing: SharingInput) = EntrySampleData.withSuggestions.copy(
        amount = "62.50",
        description = "Dinner by the river",
        categoryId = "expense_groceries",
        byHand = ByHand(amount = true, description = true, category = true),
        currencies = SampleData.currencyList.currencies,
        knownPeople = listOf("Sam", "Maya", "Kim"),
        sharing = sharing
    )

    val opened = form(SharingInput())
    val equally = form(SharingInput(friends = friends))
    val byShares = form(SharingInput(way = SharingWay.BY_SHARES, friends = friends))
    val byAmounts = form(
        SharingInput(
            way = SharingWay.BY_AMOUNTS,
            friends = listOf(FriendInput("Maya", amount = "18"), FriendInput("Omar", amount = "50"), FriendInput("Lena", amount = ""))
        )
    )

    /** After trying to save it. */
    val withProblem = byAmounts.copy(
        sharing = byAmounts.sharing?.copy(friends = byAmounts.sharing.friends.take(2))
    ).checkSharing()
    val paidByOther = form(SharingInput(isPaidByOther = true, payer = "Omar", people = 4))

    private val categories = EntrySampleData.expense.associateBy { it.id }
    private val unit = SampleData.wallets.first { it.id == "w1" }.unit

    private fun debt(person: String, direction: DebtDirection, paid: String? = null) = PersonDebtWithPayments(
        PersonDebt(id = person, person = person, direction = direction, amount = BigDecimal("15.00"), currency = "USD", date = SampleData.NOW, expenseId = "dinner"),
        listOfNotNull(paid?.let { DebtPayment(id = "p", debtId = person, amount = BigDecimal(it), date = SampleData.NOW) })
    )

    private fun row(fromWalletId: String?, sharing: ListedSharing) = ListedTransaction(
        item = TransactionWithCategory(
            transaction = Transaction(
                id = "dinner", amount = BigDecimal("15.00"), type = TransactionType.EXPENSE, description = "Dinner by the river",
                categoryId = "expense_groceries", fromWalletId = fromWalletId, toWalletId = null, timestamp = SampleData.NOW,
                sharedTotal = BigDecimal("60.00")
            ),
            category = categories["expense_groceries"], currentWalletId = fromWalletId.orEmpty(), unit = unit
        ),
        fromWalletName = "Everyday account".takeIf { fromWalletId != null },
        sharing = sharing
    )

    private val threeDebts = listOf(debt("Maya", DebtDirection.LENT, "15.00"), debt("Omar", DebtDirection.LENT, "5.00"), debt("Lena", DebtDirection.LENT))

    val listed = row("w1", ListedSharing(threeDebts, lentHere = BigDecimal("45.00")))

    /** In a list of one category. */
    val ownPart = row("w1", ListedSharing(threeDebts))
    val listedPaidByOther = row(null, ListedSharing(listOf(debt("Omar", DebtDirection.BORROWED))))

    val debtOfExpense = SampleData.personDebt.copy(
        row = SampleData.personDebt.row?.let { row -> row.copy(item = row.item.copy(debt = row.item.debt.copy(expenseId = "dinner"))) },
        expenseName = UiText.Plain("Dinner by the river")
    )
}
