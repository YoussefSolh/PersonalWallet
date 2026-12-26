package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The backup in a form that can be written and read again, whatever is stored on this phone. One value that there is no
 * room for must never keep all others from being saved. It is brought to the nearest one there is room for, and where
 * nobody can say what that would be, its record is left out. [BackupData.flaws] names them.
 *
 * The balance of a wallet stays what the user sees, as far as it can: without a transaction the wallet has started with another one.
 */
fun BackupData.mended(): BackupData =
    if (flaws.isEmpty() && isWithinLimits { requireWithinLimits() }) this else BackupMender(this).mend()

private inline fun isWithinLimits(check: () -> Unit): Boolean = try {
    check()
    true
} catch (_: IllegalArgumentException) {
    false
} catch (_: DomainException) {
    false
}

private class BackupMender(private val data: BackupData) {
    private val flaws = LinkedHashSet<BackupFlaw>(data.flaws)

    fun mend(): BackupData {
        val transactions = data.transactions.mend(RecordKind.TRANSACTION, { it.description }, { it.requireWithinLimits() }) { it.mended() }
        val categories = data.categories
            .mendNewest(RecordKind.CATEGORY, { it.name }, { it.updatedAt }, { it.requireWithinLimits() }) {
                it.copy(createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate())
            }
        val debts = data.personDebts
            .mendNewest(RecordKind.DEBT, { it.person }, { it.updatedAt }, { it.requireWithinLimits() }, isFrequent = true) {
                it.copy(
                    amount = it.amount.rounded(), date = it.date.toNearestDate(), dueDate = it.dueDate?.toNearestDate(),
                    createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
                )
            }
        val personOf = debts.associate { it.id to it.person }
        val debtPayments = data.debtPayments.filter { it.debtId in personOf }
            .mendNewest(RecordKind.DEBT, { personOf[it.debtId].orEmpty() }, { it.date }, { it.requireWithinLimits() }, isFrequent = true) {
                it.copy(amount = it.amount.rounded(), date = it.date.toNearestDate(), createdAt = it.createdAt.toNearestDate())
            }.withoutLostHalves()
        val mended = withCircles().withLoans().withBelongings().copy(
            categories = categories,
            personDebts = debts,
            debtPayments = debtPayments,
            currencies = data.currencies.mendNewest(RecordKind.CURRENCY, { it.code }, { it.updatedAt }, { it.requireWithinLimits() }) {
                val rate = it.exchangeRateToDefault.rounded().takeIf(BigDecimal::isStorable)
                val second = it.secondRate?.rounded()?.takeIf(BigDecimal::isStorable)
                it.copy(
                    // Without a rate the user is asked for one
                    exchangeRateToDefault = rate ?: if (it.isDefault) BigDecimal.ONE else BigDecimal.ZERO,
                    secondRate = second, usesSecondRate = it.usesSecondRate && second != null, decimals = it.decimals.toNearestDecimals(),
                    createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate(), lastRateUpdate = it.lastRateUpdate?.toNearestDate()
                )
            },
            budgets = data.budgets.mendNewest(RecordKind.BUDGET, { "" }, { it.updatedAt }, { it.requireWithinLimits() }) {
                it.copy(
                    amount = it.amount.rounded(), startDate = it.startDate?.toNearestDate(),
                    createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
                )
            },
            recurring = data.recurring.map { it.withStorableStart() }
                .mendNewest(RecordKind.RECURRING, { it.description }, { it.updatedAt }, { it.requireWithinLimits() }) { stored ->
                    val sound = stored.copy(nextIndex = stored.nextIndex.toNearestCounter())
                    // The next date is what counts, and not how many there were before it
                    (if (sound.startDate.isStorableDate()) sound else sound.countedFromNext()).let {
                        it.copy(
                            amount = it.amount.rounded(), instalmentTotal = it.instalmentTotal?.rounded(),
                            previousAmount = it.previousAmount?.rounded()?.takeIf(BigDecimal::isStorable),
                            startDate = it.startDate.toNearestDate(), endDate = it.endDate?.toNearestDate(),
                            trialEndsOn = it.trialEndsOn?.toNearestDay(), amountChangedOn = it.amountChangedOn?.toNearestDay(),
                            createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
                        )
                    }
                },
            debitCards = data.debitCards.mendNewest(RecordKind.DEBIT_CARD, { it.name }, { it.updatedAt }, { it.requireWithinLimits() }) {
                it.copy(createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate())
            },
            attachments = data.attachments.mend(RecordKind.PHOTO, { "" }, { it.requireWithinLimits() }) { it.copy(createdAt = it.createdAt.toNearestDate()) },
            timestamp = data.timestamp.toNearestDate()
        )
        val (wallets, counted) = balanced(transactions)
        val without = counted.withoutLostPartners().withoutLostOwners(mended)
        return mended.copy(wallets = wallets, transactions = without, flaws = flaws.toList())
    }

    /** Only what is not sound is changed, and only what is not sound even then is left out. */
    private inline fun <T> List<T>.mend(kind: RecordKind, name: (T) -> String, check: (T) -> Unit, change: (T) -> T): List<T> = mapNotNull { stored ->
        if (isWithinLimits { check(stored) }) return@mapNotNull stored
        val changed = change(stored)
        val isSound = isWithinLimits { check(changed) }
        flaws += BackupFlaw(kind, name(stored), isLeftOut = !isSound)
        changed.takeIf { isSound }
    }

    /** The same for the newest of them, as many as there is room for. The others are named too: nothing is left out in silence. */
    private inline fun <T> List<T>.mendNewest(
        kind: RecordKind, name: (T) -> String, noinline changedAt: (T) -> Long, check: (T) -> Unit, isFrequent: Boolean = false, change: (T) -> T
    ): List<T> = newestOf(kind, name, isFrequent, changedAt).mend(kind, name, check, change)

    private inline fun <T> List<T>.newestOf(kind: RecordKind, name: (T) -> String, isFrequent: Boolean = false, noinline changedAt: (T) -> Long): List<T> {
        val kept = newest(isFrequent, changedAt)
        if (kept.size < size) (this - kept.toSet()).forEach { flaws += BackupFlaw(kind, name(it), isLeftOut = true) }
        return kept
    }

    private fun Transaction.mended(): Transaction {
        val isRateSound = amountInDefaultCurrency.isStorable() && exchangeRate.isStorable()
        val amount = amount.rounded()
        return copy(
            amount = amount,
            destinationAmount = destinationAmount?.rounded(),
            // Zero says that nobody knows what it was worth on its day
            amountInDefaultCurrency = if (isRateSound) amountInDefaultCurrency else BigDecimal.ZERO,
            exchangeRate = if (isRateSound) exchangeRate else BigDecimal.ZERO,
            sharedTotal = sharedTotal?.rounded()?.let { if (it.isStorable()) it else amount },
            parts = if (parts.all { it.amount.isStorable() }) parts else emptyList(),
            timestamp = timestamp.toNearestDate(), createdAt = createdAt.toNearestDate(), updatedAt = updatedAt.toNearestDate()
        )
    }

    private fun withCircles(): BackupData {
        val usual = data.circlePayments.filter { it.direction == CirclePaymentDirection.PAID_IN && it.amount.signum() > 0 && it.amount.isStorable() }
            .associate { it.circleId to it.amount }
        val circles = data.circles.mendNewest(RecordKind.CIRCLE, { it.name }, { it.updatedAt }, { it.requireWithinLimits() }) {
            val contribution = it.contribution.rounded().takeIf { amount -> amount.isStorable() && amount.signum() > 0 }
            it.copy(
                // What was paid last is the best that anybody can say
                contribution = contribution ?: usual[it.id] ?: it.contribution,
                startDay = it.startDay.toNearestDay(), closedDay = it.closedDay?.toNearestDay(), settledDay = it.settledDay?.toNearestDay(),
                createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
            )
        }
        val nameOf = circles.associate { it.id to it.name }
        return data.copy(
            circles = circles,
            circleMembers = data.circleMembers.filter { it.circleId in nameOf }
                .mendNewest(RecordKind.CIRCLE, { nameOf[it.circleId].orEmpty() }, { it.createdAt }, { it.requireWithinLimits() }, isFrequent = true) { it.copy(createdAt = it.createdAt.toNearestDate()) },
            circlePayments = data.circlePayments.filter { it.circleId in nameOf }
                .mendNewest(RecordKind.CIRCLE, { nameOf[it.circleId].orEmpty() }, { it.day }, { it.requireWithinLimits() }, isFrequent = true) {
                    it.copy(amount = it.amount.rounded(), day = it.day.toNearestDay(), createdAt = it.createdAt.toNearestDate())
                }
        )
    }

    private fun BackupData.withLoans(): BackupData {
        val loans = loans.mendNewest(RecordKind.LOAN, { it.name }, { it.updatedAt }, { it.requireWithinLimits() }) {
            it.copy(
                borrowed = it.borrowed?.rounded()?.takeIf(BigDecimal::isStorable),
                owedAtStart = it.owedAtStart.rounded().max(BigDecimal.ZERO), payment = it.payment.rounded().max(BigDecimal.ZERO),
                ratePerYear = if (it.ratePerYear.isStorable()) it.ratePerYear else BigDecimal.ZERO,
                startedOn = it.startedOn.toNearestDay(), firstDueDay = it.firstDueDay.toNearestDay(),
                createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
            )
        }
        val nameOf = loans.associate { it.id to it.name }
        return copy(
            loans = loans,
            loanPayments = loanPayments.filter { it.loanId in nameOf }
                .mendNewest(RecordKind.LOAN, { nameOf[it.loanId].orEmpty() }, { it.day }, { it.requireWithinLimits() }, isFrequent = true) {
                    it.copy(
                        principal = it.principal.rounded(), interest = it.interest.rounded(), extra = it.extra.rounded(),
                        day = it.day.toNearestDay(), dueDay = it.dueDay?.toNearestDay(), createdAt = it.createdAt.toNearestDate()
                    )
                }
        )
    }

    private fun BackupData.withBelongings(): BackupData {
        val belongings = belongings.mendNewest(RecordKind.BELONGING, { it.name }, { it.updatedAt }, { it.requireWithinLimits() }) {
            it.copy(
                quantity = it.quantity?.rounded()?.takeIf(BigDecimal::isStorable),
                createdAt = it.createdAt.toNearestDate(), updatedAt = it.updatedAt.toNearestDate()
            )
        }
        val nameOf = belongings.associate { it.id to it.name }
        return copy(
            belongings = belongings,
            belongingValues = belongingValues.filter { it.belongingId in nameOf }
                .mendNewest(RecordKind.BELONGING, { nameOf[it.belongingId].orEmpty() }, { it.day }, { it.requireWithinLimits() }, isFrequent = true) {
                    it.copy(value = it.value.rounded(), day = it.day.toNearestDay(), createdAt = it.createdAt.toNearestDate())
                }
        )
    }

    // Balances

    /** The wallets, each with a start from which the [transactions] lead to its balance, and the transactions that are left. */
    private fun balanced(transactions: List<Transaction>): Pair<List<Wallet>, List<Transaction>> {
        val stored = data.wallets.newestOf(RecordKind.WALLET, { it.name }) { it.updatedAt }
        var counted = transactions
        var changes = counted.changes()
        // Many large amounts can come to more than there is room for, although each of them is storable
        while (true) {
            val overflowing = stored.firstOrNull { (changes[it.id] ?: BigDecimal.ZERO).isStorable().not() } ?: break
            val largest = counted.filter { !it.isDeleted && (it.fromWalletId == overflowing.id || it.toWalletId == overflowing.id) }
                .maxBy { it.destinationAmount?.max(it.amount) ?: it.amount }
            flaws += BackupFlaw(RecordKind.TRANSACTION, largest.description, isLeftOut = true)
            counted = counted - largest
            changes = counted.changes()
        }
        val byId = counted.associateBy { it.id }
        val touched = data.transactions.filter { byId[it.id]?.amount != it.amount || byId[it.id]?.destinationAmount != it.destinationAmount }
            .flatMapTo(HashSet()) { listOfNotNull(it.fromWalletId, it.toWalletId) }
        // Nobody knows which wallets those were in that could not even be read
        val isIncomplete = hasUnreadable(RecordKind.TRANSACTION)
        val wallets = stored.mapNotNull { wallet ->
            val change = changes[wallet.id] ?: BigDecimal.ZERO
            val isUntouched = !isIncomplete && wallet.id !in touched
            val wasSound = isWithinLimits { wallet.requireWithinLimits() }
            if (isUntouched && wasSound) return@mapNotNull wallet
            val balance = wallet.balance.rounded().takeIf(BigDecimal::isStorable)
            val start = listOfNotNull(balance?.minus(change), wallet.openingBalance.rounded(), BigDecimal.ZERO)
                .first { it.isStorable() && (it + change).isStorable() }
            val changed = wallet.copy(
                balance = start + change, openingBalance = start,
                goalAmount = wallet.goalAmount.orNothing(), creditLimit = wallet.creditLimit.orNothing(), interestRate = wallet.interestRate.orNothing(),
                lowBalance = wallet.lowBalance.orNothing(), openingOnBill = wallet.openingOnBill.orNothing(),
                goalDate = wallet.goalDate?.toNearestDate(), checkedUntil = wallet.checkedUntil?.toNearestDay(),
                currencyDecimals = wallet.currencyDecimals.toNearestDecimals(),
                createdAt = wallet.createdAt.toNearestDate(), updatedAt = wallet.updatedAt.toNearestDate()
            )
            val isSound = isWithinLimits { changed.requireWithinLimits() }
            // With another start and the same balance nobody would see a difference
            if (!wasSound || changed.balance.compareTo(wallet.balance) != 0) flaws += BackupFlaw(RecordKind.WALLET, wallet.name, isLeftOut = !isSound)
            changed.takeIf { isSound }
        }
        return wallets to counted
    }

    private fun List<Transaction>.changes(): Map<String, BigDecimal> =
        // Not even added up with others: a number with a billion digits takes forever
        filter { !it.isDeleted && it.amount.isCountable() && it.destinationAmount?.isCountable() != false }.changesByWallet()

    /**
     * A fee without its transfer is an ordinary expense, and a debt between two wallets without its settlement is open again.
     * What could not even be read is known only from those that name it. Otherwise such a link is nothing new, and stays.
     */
    private fun List<Transaction>.withoutLostPartners(): List<Transaction> {
        val named = if (hasUnreadable(RecordKind.TRANSACTION)) mapNotNull { it.relatedTransactionId } else data.transactions.map { it.id }
        val lost = named.toHashSet() - mapTo(HashSet()) { it.id }
        if (lost.isEmpty()) return this
        return map { if (it.relatedTransactionId in lost) it.copy(relatedTransactionId = null, debtSettled = false) else it }
    }

    /**
     * What nobody names any more could not be deleted by anybody either. It only changes the balance from now on.
     * An owner that could not even be read has not said what it had booked, so then it is all that nobody names.
     */
    private fun List<Transaction>.withoutLostOwners(kept: BackupData): List<Transaction> {
        val isAnyUnreadable = hasUnreadable(RecordKind.DEBT, RecordKind.CIRCLE, RecordKind.LOAN)
        val lost = (if (isAnyUnreadable) mapTo(HashSet()) { it.id } else data.bookings()) - kept.bookings()
        if (lost.isEmpty()) return this
        return map {
            if (it.id !in lost || it.categoryId !in SystemCategories.bookedElsewhereIds) return@map it
            it.copy(categoryId = if (it.type == TransactionType.INCOME) SystemCategories.ADJUSTMENT_INCOME else SystemCategories.ADJUSTMENT_EXPENSE)
        }
    }

    /** The other half has gone with its debt. This one is a payment like any other from now on, as after a restore. */
    private fun List<DebtPayment>.withoutLostHalves(): List<DebtPayment> {
        val halves = mapNotNull { it.setOffId }.groupingBy { it }.eachCount()
        return map { if (it.setOffId == null || halves[it.setOffId] == 2) it else it.copy(setOffId = null) }
    }

    /** Those that were lost before anything was mended, while they were read. */
    private fun hasUnreadable(vararg kinds: RecordKind): Boolean = data.flaws.any { it.kind in kinds }

    private fun BackupData.bookings(): Set<String> = buildSet {
        personDebts.mapNotNullTo(this) { it.transactionId }
        debtPayments.mapNotNullTo(this) { it.transactionId }
        circlePayments.mapNotNullTo(this) { it.transactionId }
        loans.mapNotNullTo(this) { it.receivedTransactionId }
        loanPayments.forEach { addAll(listOfNotNull(it.transactionId, it.interestTransactionId)) }
    }

    // Numbers

    /** With fewer decimals, if that is all that is wrong with it. */
    private fun BigDecimal.rounded(): BigDecimal =
        if (isStorable() || !isCountable()) this else setScale(Limits.STORED_DECIMALS, RoundingMode.HALF_EVEN)

    private fun BigDecimal?.orNothing(): BigDecimal? = this?.rounded()?.takeIf(BigDecimal::isStorable)

    /** Whether it is small enough to calculate with. */
    private fun BigDecimal.isCountable(): Boolean = precision().toLong() - scale() in -LARGEST_EXPONENT..LARGEST_EXPONENT

    private companion object {
        const val LARGEST_EXPONENT = 1_000L
    }
}
