package com.youssefsolh.personalwallet.domain.worth

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/** What changed about a thing, with all it takes to undo that. */
data class BelongingChange(val id: String, val before: BelongingWithValues?, val after: BelongingWithValues?)

/** Things the user owns, with the values that they have entered. No wallet has a part in it. */
class BelongingUseCase @Inject constructor(
    private val belongings: BelongingRepository,
    private val transactionRunner: TransactionRunner
) {
    suspend fun create(belonging: Belonging, value: BigDecimal, day: Long, now: Long): Result<BelongingChange> = resultOf {
        transactionRunner.runInTransaction {
            belongings.insert(belonging)
            put(belonging.id, value, day, now)
            BelongingChange(belonging.id, before = null, after = belongings.getById(belonging.id))
        }
    }

    suspend fun edit(belonging: Belonging, now: Long): Result<BelongingChange> = changing(belonging.id, now) { before ->
        // The currency belongs to the values
        belongings.update(belonging.copy(currency = before.belonging.currency, createdAt = before.belonging.createdAt, updatedAt = now))
    }

    /** Zero from the day on which the user did not have it any more. */
    suspend fun setValue(id: String, value: BigDecimal, day: Long, now: Long): Result<BelongingChange> = changing(id, now) { put(id, value, day, now) }

    suspend fun removeValue(id: String, value: BelongingValue, now: Long): Result<BelongingChange> = changing(id, now) { belongings.deleteValue(value) }

    /** It leaves the past as well. Something that was sold gets the value zero instead. */
    suspend fun delete(id: String, now: Long): Result<BelongingChange> = resultOf {
        transactionRunner.runInTransaction {
            val before = find(id)
            belongings.update(before.belonging.copy(isDeleted = true, updatedAt = now))
            BelongingChange(id, before, after = null)
        }
    }

    /** Puts everything back as it was, unless something has changed about it since. */
    suspend fun undo(change: BelongingChange, now: Long): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val current = belongings.getById(change.id)
            if (current?.belonging?.updatedAt != change.after?.belonging?.updatedAt || current?.values?.map { it.id } != change.after?.values?.map { it.id }) {
                throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It has changed since")
            }
            val before = change.before
            if (before == null) {
                current?.let { belongings.update(it.belonging.copy(isDeleted = true, updatedAt = now)) }
                return@runInTransaction
            }
            belongings.update(before.belonging.copy(updatedAt = now))
            if (current == null) return@runInTransaction
            current.values.filter { value -> before.values.none { it.id == value.id } }.forEach { belongings.deleteValue(it) }
            before.values.filter { value -> current.values.none { it.id == value.id } }.forEach { belongings.putValue(it) }
        }
    }

    private suspend fun changing(id: String, now: Long, act: suspend (BelongingWithValues) -> Unit): Result<BelongingChange> = resultOf {
        transactionRunner.runInTransaction {
            val before = find(id)
            act(before)
            // So that an undo can tell whether anything came after this
            belongings.update(find(id).belonging.copy(updatedAt = maxOf(now, before.belonging.updatedAt + 1)))
            BelongingChange(id, before, belongings.getById(id))
        }
    }

    private suspend fun put(id: String, value: BigDecimal, day: Long, now: Long) {
        require(value.signum() >= 0) { "Nothing is worth less than nothing" }
        belongings.putValue(BelongingValue(UUID.randomUUID().toString(), id, day, value.requireStorable(), createdAt = now))
    }

    private suspend fun find(id: String): BelongingWithValues =
        belongings.getById(id) ?: throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It is gone already")
}
