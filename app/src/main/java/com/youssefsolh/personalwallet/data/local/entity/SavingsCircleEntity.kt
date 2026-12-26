package com.youssefsolh.personalwallet.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import java.math.BigDecimal

@Entity(tableName = "savings_circles", indices = [Index("userId")])
data class SavingsCircleEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val name: String,
    val currency: String,
    val contribution: String,
    val frequency: String,
    val startDay: Long,
    val rounds: Int,
    val isOrganiser: Boolean,
    val walletId: String?,
    val note: String,
    val closedDay: Long?,
    val settledDay: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean
)

fun SavingsCircleEntity.toDomain() = SavingsCircle(
    id = id,
    name = name,
    currency = currency,
    contribution = BigDecimal(contribution),
    frequency = RecurrenceFrequency.valueOf(frequency),
    startDay = startDay,
    rounds = rounds,
    isOrganiser = isOrganiser,
    walletId = walletId,
    note = note,
    closedDay = closedDay,
    settledDay = settledDay,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun SavingsCircle.toEntity(userId: String) = SavingsCircleEntity(
    id = id,
    userId = userId,
    name = name,
    currency = currency,
    contribution = contribution.toPlainString(),
    frequency = frequency.name,
    startDay = startDay,
    rounds = rounds,
    isOrganiser = isOrganiser,
    walletId = walletId,
    note = note,
    closedDay = closedDay,
    settledDay = settledDay,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

@Entity(tableName = "circle_members", indices = [Index("userId"), Index("circleId")])
data class CircleMemberEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val circleId: String,
    val name: String,
    val isMe: Boolean,
    val place: Int?,
    val isHalf: Boolean,
    val createdAt: Long
)

fun CircleMemberEntity.toDomain() = CircleMember(
    id = id,
    circleId = circleId,
    name = name,
    isMe = isMe,
    place = place,
    isHalf = isHalf,
    createdAt = createdAt
)

fun CircleMember.toEntity(userId: String) = CircleMemberEntity(
    id = id,
    userId = userId,
    circleId = circleId,
    name = name,
    isMe = isMe,
    place = place,
    isHalf = isHalf,
    createdAt = createdAt
)

@Entity(tableName = "circle_payments", indices = [Index("userId"), Index("circleId"), Index("transactionId")])
data class CirclePaymentEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    val circleId: String,
    val memberId: String,
    val round: Int,
    val direction: String,
    val amount: String,
    val day: Long,
    val transactionId: String?,
    val method: String?,
    val createdAt: Long
)

fun CirclePaymentEntity.toDomain() = CirclePayment(
    id = id,
    circleId = circleId,
    memberId = memberId,
    round = round,
    direction = CirclePaymentDirection.valueOf(direction),
    amount = BigDecimal(amount),
    day = day,
    transactionId = transactionId,
    method = method?.let { CirclePaymentMethod.valueOf(it) },
    createdAt = createdAt
)

fun CirclePayment.toEntity(userId: String) = CirclePaymentEntity(
    id = id,
    userId = userId,
    circleId = circleId,
    memberId = memberId,
    round = round,
    direction = direction.name,
    amount = amount.toPlainString(),
    day = day,
    transactionId = transactionId,
    method = method?.name,
    createdAt = createdAt
)
