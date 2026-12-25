package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.DebitCardDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DebitCardRepositoryImpl @Inject constructor(
    private val dao: DebitCardDao,
    private val owner: DataOwner
) : DebitCardRepository {

    override fun getAllIncludingDeleted(): Flow<List<DebitCard>> = flow {
        emitAll(dao.getAllIncludingDeleted(owner.id()).map { cards -> cards.map { it.toDomain() } })
    }

    override suspend fun getEvenIfDeleted(id: String): DebitCard? = dao.getEvenIfDeleted(id, owner.id())?.toDomain()

    override suspend fun insert(card: DebitCard) = dao.insert(card.toEntity(owner.id()))

    override suspend fun update(card: DebitCard) = dao.update(card.toEntity(owner.id()))

    override suspend fun deleteOf(walletId: String) = dao.deleteOf(walletId, owner.id())
}
