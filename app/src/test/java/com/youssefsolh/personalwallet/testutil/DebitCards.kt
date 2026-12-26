package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In memory, and followed like the table. */
class FakeDebitCards(vararg cards: DebitCard) : DebitCardRepository {
    val all = MutableStateFlow(cards.toList())

    override fun getAllIncludingDeleted(): Flow<List<DebitCard>> = all
    override suspend fun getEvenIfDeleted(id: String): DebitCard? = all.value.find { it.id == id }
    override suspend fun insert(card: DebitCard) = all.update { it + card }
    override suspend fun update(card: DebitCard) = all.update { cards -> cards.map { if (it.id == card.id) card else it } }
    override suspend fun deleteOf(walletId: String) =
        all.update { cards -> cards.map { if (it.walletId == walletId) it.copy(isDeleted = true) else it } }
}
