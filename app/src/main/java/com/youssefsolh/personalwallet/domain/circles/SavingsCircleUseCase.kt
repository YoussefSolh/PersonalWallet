package com.youssefsolh.personalwallet.domain.circles

import com.youssefsolh.personalwallet.domain.circles.CircleBook.Companion.total
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** How something was paid: when, through which wallet if any, and for the list of an organiser in which way. */
data class HowPaid(val day: Long, val walletId: String? = null, val method: CirclePaymentMethod? = null)

/** Payments as they were before they were taken back. */
data class RemovedPayments(val payments: List<CirclePayment>, val transactions: List<DeletedTransaction>)

/** What has to come back with a circle. */
data class DeletedCircle(val circle: SavingsCircle, val transactions: List<DeletedTransaction>)

/**
 * A group that saves together, see [CircleBook].
 *
 * The user's own money is recorded in a wallet as a transaction, so that the balance is right. It is not income or
 * spending, and reports and budgets leave it out. The circle and its transactions always change together.
 */
class SavingsCircleUseCase @Inject constructor(
    private val circles: CircleRepository,
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransaction: AddTransactionUseCase,
    private val deleteTransaction: DeleteTransactionUseCase,
    private val undoDeleteTransaction: UndoDeleteTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    /**
     * Adds a circle. One that has begun already can be [upToDate]: then everything before [today] counts as paid and
     * handed over. No wallet changes, because their balances have all that in them.
     */
    suspend fun create(circle: SavingsCircle, members: List<CircleMember>, upToDate: Boolean, today: Long): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            circles.insert(circle, members)
            if (upToDate) circles.insertPayments(earlier(CircleBook(circle, members), today))
        }
    }

    private fun earlier(book: CircleBook, today: Long): List<CirclePayment> =
        (1..book.circle.rounds).takeWhile { book.dayOf(it) < today }.flatMap { round ->
            val how = HowPaid(book.dayOf(round))
            book.members.map { book.payment(it, round, CirclePaymentDirection.PAID_IN, book.shareOf(it), how) } +
                book.membersAt(round).map { book.payment(it, round, CirclePaymentDirection.GOT_POT, book.potOf(it), how) }
        }

    /**
     * Changes what the circle is called, its days and its shares. Once something was paid the amount, the currency and how
     * often it is paid stay, a share with a payment stays, and so do the rounds that were paid for.
     */
    suspend fun edit(circle: SavingsCircle, members: List<CircleMember>): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = find(circle.id)
            val removed = current.members.filter { old -> members.none { it.id == old.id } }
            val removedIds = removed.map { it.id }
            if (current.payments.isNotEmpty()) {
                val before = current.circle
                require(
                    before.currency == circle.currency && before.frequency == circle.frequency &&
                        before.contribution.compareTo(circle.contribution) == 0
                ) { "Something was paid already" }
                require(current.payments.none { payment -> payment.memberId in removedIds || payment.round > circle.rounds }) { "It has payments" }
                require(current.fewestRounds <= circle.rounds) { "The money for more rounds was handed over" }
                members.forEach { member ->
                    val old = current.members.firstOrNull { it.id == member.id } ?: return@forEach
                    val hasPayments = current.payments.any { it.memberId == member.id }
                    require(!hasPayments || old.isHalf == member.isHalf && old.isMe == member.isMe) { "The share has payments" }
                    require(old.place == member.place || old.place.let { it == null || !current.isHandedOver(it) }) { "It has got the pot" }
                }
            }
            circles.update(circle.copy(updatedAt = System.currentTimeMillis()))
            removed.forEach { circles.deleteMember(it) }
            val (kept, added) = members.partition { member -> current.members.any { it.id == member.id } }
            circles.updateMembers(kept)
            circles.insertMembers(added)
            if (current.circle.name != circle.name) rename(current, circle.name)
        }
    }

    private suspend fun rename(book: CircleBook, name: String) = book.transactionIds().forEach { id ->
        transactionRepository.getTransactionById(id)?.let {
            transactionRepository.updateTransaction(it.copy(description = label(name), updatedAt = System.currentTimeMillis()))
        }
    }

    /** These shares pay in what is missing for a round, or only [amount] of it. [undo] takes what it returns. */
    suspend fun payIn(
        circleId: String,
        round: Int,
        memberIds: Set<String>,
        how: HowPaid,
        amount: BigDecimal? = null
    ): Result<List<CirclePayment>> = resultOf {
        transactionRunner.runInTransaction { find(circleId).record(CirclePaymentDirection.PAID_IN, round, memberIds, how, amount) }
    }

    /**
     * These shares, which have the same turn, get the pot, or only [amount] of it. With [keptBack] their own payment for that
     * round was taken off before it was handed over: both are written down, and the wallet gets the difference.
     */
    suspend fun getPot(
        circleId: String,
        memberIds: Set<String>,
        how: HowPaid,
        amount: BigDecimal? = null,
        keptBack: Boolean = false
    ): Result<List<CirclePayment>> = resultOf {
        transactionRunner.runInTransaction {
            val book = find(circleId)
            val round = requireNotNull(book.members.filter { it.id in memberIds }.map { it.place }.distinct().single()) { "No turn yet" }
            val pot = book.record(CirclePaymentDirection.GOT_POT, round, memberIds, how, amount)
            val isOpen = keptBack && book.members.any { it.id in memberIds && book.missing(it, round).signum() > 0 }
            pot + if (isOpen) book.record(CirclePaymentDirection.PAID_IN, round, memberIds, how, amount = null) else emptyList()
        }
    }

    private suspend fun CircleBook.record(
        direction: CirclePaymentDirection,
        round: Int,
        memberIds: Set<String>,
        how: HowPaid,
        amount: BigDecimal?
    ): List<CirclePayment> {
        check(!isClosed) { "The group has stopped" }
        val open = members.filter { it.id in memberIds }
            .map { it to if (direction == CirclePaymentDirection.PAID_IN) missing(it, round) else potLeft(it) }
            .filter { (_, missing) -> missing.signum() > 0 }
        val all = open.map { it.second }.total()
        // Answered twice, in a notification and in the app
        if (open.isEmpty()) return emptyList()
        if (amount != null && amount > all) throw DomainException(DomainError.PAYMENT_TOO_LARGE, "More than what is missing")
        var left = amount ?: all
        require(left.signum() > 0) { "A payment needs an amount" }
        val parts = open.mapNotNull { (member, missing) ->
            val part = missing.min(left)
            left -= part
            payment(member, round, direction, part, how).takeIf { part.signum() > 0 }
        }
        return book(parts, how)
    }

    /** Writes these down, and what is the user's own of it in the wallet: once, also for several shares. */
    private suspend fun CircleBook.book(parts: List<CirclePayment>, how: HowPaid): List<CirclePayment> {
        val ownIds = mine.mapTo(HashSet()) { it.id }
        val (own, others) = parts.partition { it.memberId in ownIds }
        val transactionId = how.walletId?.takeIf { own.isNotEmpty() }
            ?.let { transfer(circle, it, own.map { part -> part.amount }.total(), own.first().direction, how.day) }
        val booked = own.map { it.copy(transactionId = transactionId) } + others
        circles.insertPayments(booked)
        return booked
    }

    private suspend fun transfer(circle: SavingsCircle, walletId: String, amount: BigDecimal, direction: CirclePaymentDirection, day: Long): String {
        val wallet = walletRepository.getWalletById(walletId)
            ?: throw DomainException(DomainError.WALLET_NOT_FOUND, "This wallet no longer exists")
        if (wallet.currency != circle.currency) {
            throw DomainException(DomainError.WALLET_CURRENCY_DIFFERS, "The circle is in ${circle.currency}")
        }
        val comesIn = direction == CirclePaymentDirection.GOT_POT
        val transaction = Transaction(
            id = UUID.randomUUID().toString(),
            amount = amount,
            type = if (comesIn) TransactionType.INCOME else TransactionType.EXPENSE,
            description = label(circle.name),
            categoryId = if (comesIn) SystemCategories.CIRCLE_POT else SystemCategories.CIRCLE_PAID_IN,
            fromWalletId = if (comesIn) null else walletId,
            toWalletId = if (comesIn) walletId else null,
            timestamp = PickerDates.fromPickerMillis(day * LocalDays.DAY_MILLIS, timeOfDayFrom = System.currentTimeMillis())
        )
        addTransaction(transaction).getOrThrow()
        return transaction.id
    }

    /**
     * Takes payments back, also from the wallet. Those that went through the wallet together go together. Returns what
     * [putBack] needs, or null when they were gone already.
     */
    suspend fun undo(circleId: String, paymentIds: Set<String>): Result<RemovedPayments?> = resultOf {
        transactionRunner.runInTransaction {
            val book = find(circleId)
            val chosen = book.payments.filter { it.id in paymentIds }
            val transactionIds = chosen.mapNotNullTo(LinkedHashSet()) { it.transactionId }
            val payments = book.payments.filter { it in chosen || it.transactionId in transactionIds }
            if (payments.isEmpty()) return@runInTransaction null
            val transactions = transactionIds.mapNotNull { unbook(it) }
            payments.forEach { circles.deletePayment(it) }
            RemovedPayments(payments, transactions)
        }
    }

    /** Corrects when and how others have paid. What went through a wallet is not among it. */
    suspend fun correct(circleId: String, paymentIds: Set<String>, day: Long, method: CirclePaymentMethod?): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val payments = find(circleId).payments.filter { it.id in paymentIds && it.transactionId == null }
            payments.forEach { circles.deletePayment(it) }
            circles.insertPayments(payments.map { it.copy(day = day, method = method) })
        }
    }

    /** Puts payments back the way they were, unless something else was paid for the same round meanwhile. */
    suspend fun putBack(removed: RemovedPayments): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val book = find(removed.payments.first().circleId)
            val missing = removed.payments.filter { payment -> book.payments.none { it.id == payment.id } }
            if (missing.isEmpty()) return@runInTransaction
            // The pot of a share can have come in several parts, whatever the round
            val fits = missing.groupBy { Triple(it.memberId, it.direction, it.round.takeIf { _ -> it.direction == CirclePaymentDirection.PAID_IN }) }
                .all { (of, parts) ->
                    val (memberId, _, round) = of
                    val member = book.members.firstOrNull { it.id == memberId } ?: return@all false
                    parts.map { it.amount }.total() <= if (round != null) book.missing(member, round) else book.potLeft(member)
                }
            if (!fits) throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "Something else was paid in the meantime")
            removed.transactions.forEach { undoDeleteTransaction(it).getOrThrow() }
            circles.insertPayments(missing)
        }
    }

    /** Gives a share another turn. Returns the shares as they were, for [undoMove]. */
    suspend fun move(circleId: String, memberId: String, target: SwapTarget, today: Long): Result<List<CircleMember>> = resultOf {
        transactionRunner.runInTransaction {
            val book = find(circleId)
            val member = book.members.first { it.id == memberId }
            // Somebody may have got the pot while the choice was on the screen
            require(target in book.swapTargets(member, today)) { "This turn is no longer free" }
            circles.updateMembers(book.swapped(member, target))
            listOf(member) + target.others
        }
    }

    suspend fun undoMove(before: List<CircleMember>): Result<Unit> = resultOf { circles.updateMembers(before) }

    // When a group stops early

    /** Nothing is asked for any more. What is open stays open, see [CircleBook.worth]. */
    suspend fun stop(circleId: String, day: Long): Result<Unit> = change(circleId) { it.copy(closedDay = day) }

    suspend fun goOn(circleId: String): Result<Unit> = change(circleId) { it.copy(closedDay = null, settledDay = null) }

    /** The user has said that nothing more will come of what is open. */
    suspend fun settle(circleId: String, day: Long): Result<Unit> = change(circleId) { it.copy(settledDay = day) }

    suspend fun unsettle(circleId: String): Result<Unit> = change(circleId) { it.copy(settledDay = null) }

    private suspend fun change(circleId: String, change: (SavingsCircle) -> SavingsCircle): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            circles.update(change(find(circleId).circle).copy(updatedAt = System.currentTimeMillis()))
        }
    }

    /** After the group has stopped: some of what is open was paid, to the user or by the user. */
    suspend fun payOpen(circleId: String, amount: BigDecimal, how: HowPaid): Result<List<CirclePayment>> = resultOf {
        require(amount.signum() > 0) { "A payment needs an amount" }
        transactionRunner.runInTransaction {
            val book = find(circleId)
            check(book.isClosed) { "The group goes on" }
            if (amount > book.worth.abs()) throw DomainException(DomainError.PAYMENT_TOO_LARGE, "More than what is open")
            book.book(book.divideOpen(amount).map { book.payment(it.member, it.round, it.direction, it.amount, how) }, how)
        }
    }

    /** Deletes the circle as if it had never been there: the wallets go back too. */
    suspend fun delete(circleId: String): Result<DeletedCircle> = resultOf {
        transactionRunner.runInTransaction {
            val book = find(circleId)
            val transactions = book.transactionIds().mapNotNull { unbook(it) }
            circles.update(book.circle.copy(isDeleted = true, updatedAt = System.currentTimeMillis()))
            DeletedCircle(book.circle, transactions)
        }
    }

    suspend fun restore(deleted: DeletedCircle): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            if (circles.getById(deleted.circle.id) != null) return@runInTransaction
            circles.update(deleted.circle.copy(updatedAt = System.currentTimeMillis()))
            if (circles.getById(deleted.circle.id) == null) throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It was cleared away")
            deleted.transactions.forEach { undoDeleteTransaction(it).getOrThrow() }
        }
    }

    private suspend fun find(circleId: String): CircleBook = circles.getById(circleId)?.book()
        ?: throw DomainException(DomainError.CIRCLE_NOT_FOUND, "This circle no longer exists")

    private fun CircleBook.transactionIds(): Set<String> = payments.mapNotNullTo(LinkedHashSet()) { it.transactionId }

    private fun label(name: String): String = name.cutTo(Limits.DESCRIPTION_LENGTH)

    private suspend fun unbook(transactionId: String): DeletedTransaction? {
        // Gone when its wallet was deleted; then there is no balance to correct either
        val transaction = transactionRepository.getTransactionById(transactionId) ?: return null
        return deleteTransaction(transaction, fromDebt = true).getOrThrow()
    }

    private fun CircleBook.payment(member: CircleMember, round: Int, direction: CirclePaymentDirection, amount: BigDecimal, how: HowPaid) =
        CirclePayment(
            id = UUID.randomUUID().toString(),
            circleId = circle.id,
            memberId = member.id,
            round = round,
            direction = direction,
            amount = amount,
            day = how.day,
            method = how.method
        )
}
