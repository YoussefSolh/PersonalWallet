package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.data.importing.ImportRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.CircleRepositoryImpl
import com.youssefsolh.personalwallet.data.repository.EntryHistoryImpl
import com.youssefsolh.personalwallet.data.repository.LoanRepositoryImpl
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.matching.BankGroups
import com.youssefsolh.personalwallet.domain.matching.MatchStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.OpenPayments
import com.youssefsolh.personalwallet.domain.matching.SaveStatementUseCase
import com.youssefsolh.personalwallet.domain.matching.UndoStatementUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase

/** Everything that matching with the bank has to do with, on the database of [room]. */
class Statements(room: RoomWallet) {
    val loans = LoanRepositoryImpl(room.database.loanDao(), room.owner, room.runner)
    val circles = CircleRepositoryImpl(room.database.savingsCircleDao(), room.owner, room.runner)
    val loanUseCase =
        LoanUseCase(loans, room.recurring, room.wallets, room.currencies, room.transactions, room.add, room.delete, room.undoDelete, room.runner)
    val circleUseCase = SavingsCircleUseCase(circles, room.transactions, room.wallets, room.add, room.delete, room.undoDelete, room.runner)
    val answerBill = AnswerBillUseCase(room.recurring, room.wallets, room.add, room.runner, loanUseCase)
    val addDue = AddDueTransactionsUseCase(room.recurring, room.wallets, room.add, room.runner, FakeDailyWork())
    val openPayments = OpenPayments(
        room.recurring, room.wallets, circles, loans, loanUseCase, answerBill,
        UndoAddedBillUseCase(answerBill, room.undoSaved, room.runner, room.recurring, loanUseCase), circleUseCase, room.cards
    )
    val match = MatchStatementUseCase(
        room.wallets, room.categories, room.currencies, room.transactions, ImportRepositoryImpl(room.database.importDao(), room.owner),
        EntryHistoryImpl(room.database.entryHistoryDao(), room.owner), room.list, { ImportSamples.builtInNames }, BankGroups(room.debts, loans), openPayments
    )
    val save = SaveStatementUseCase(room.transactions, room.wallets, room.add, room.update, openPayments, room.runner)
    val undo = UndoStatementUseCase(room.transactions, room.wallets, room.delete, room.undoSaved, openPayments, room.runner)
}
