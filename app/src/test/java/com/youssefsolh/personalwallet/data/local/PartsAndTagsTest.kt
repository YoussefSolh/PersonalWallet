package com.youssefsolh.personalwallet.data.local

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.tagsFromText
import com.youssefsolh.personalwallet.data.local.entity.tagsToText
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.hasSoundParts
import com.youssefsolh.personalwallet.domain.model.shares
import org.junit.Test
import java.math.BigDecimal

class PartsAndTagsTest {

    private val receipt = Transaction(
        id = "t", amount = BigDecimal("55.00"), type = TransactionType.EXPENSE, description = "Market", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = 1, updatedAt = 1,
        parts = listOf(
            TransactionPart("food", BigDecimal("40.00")),
            TransactionPart("home", BigDecimal("15.00"), "Soap \"extra\", \u0635\u0627\u0628\u0648\u0646")
        ),
        tags = listOf("Holiday 2027", "50% \"off\"")
    )

    @Test
    fun `parts and tags come back as they were stored`() {
        assertThat(receipt.toEntity("u").toDomain()).isEqualTo(receipt)
        val plain = receipt.copy(parts = emptyList(), tags = emptyList())
        assertThat(plain.toEntity("u").parts).isNull()
        assertThat(plain.toEntity("u").tags).isNull()
        assertThat(plain.toEntity("u").toDomain()).isEqualTo(plain)
    }

    @Test
    fun `a transaction counts for its parts, or for its own category`() {
        assertThat(receipt.shares).isEqualTo(receipt.parts)
        assertThat(receipt.copy(parts = emptyList()).shares).containsExactly(TransactionPart("food", BigDecimal("55.00")))
    }

    @Test
    fun `parts have to make up the whole`() {
        assertThat(receipt.hasSoundParts).isTrue()
        assertThat(receipt.copy(amount = BigDecimal("55.01")).hasSoundParts).isFalse()
        assertThat(receipt.copy(categoryId = "home").hasSoundParts).isFalse()
        assertThat(receipt.copy(type = TransactionType.TRANSFER).hasSoundParts).isFalse()
        assertThat(receipt.copy(parts = receipt.parts.take(1), amount = BigDecimal("40.00")).hasSoundParts).isFalse()
    }

    @Test
    fun `a tag is one line without anything around it, and only there once`() {
        assertThat(tagsToText(listOf(" Work ", "", "Two\nlines", "Work"))).isEqualTo("\nWork\nTwo lines\n")
        assertThat(tagsFromText("\nWork\nTwo lines\n")).containsExactly("Work", "Two lines").inOrder()
        assertThat(tagsToText(listOf(" "))).isNull()
    }
}
