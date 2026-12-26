package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

class FakeBelongingRepository : BelongingRepository {
    private val things = MutableStateFlow(emptyMap<String, Belonging>())
    private val values = MutableStateFlow(emptyList<BelongingValue>())

    private fun all() = things.value.values.filterNot { it.isDeleted }
        .map { thing -> BelongingWithValues(thing, values.value.filter { it.belongingId == thing.id }.sortedBy { it.day }) }

    override fun observeAll(): Flow<List<BelongingWithValues>> = combine(things, values) { _, _ -> all() }
    override suspend fun getById(id: String) = all().find { it.belonging.id == id }
    override suspend fun insert(belonging: Belonging) = update(belonging)
    override suspend fun update(belonging: Belonging) { things.value += belonging.id to belonging }
    override suspend fun putValue(value: BelongingValue) {
        values.value = values.value.filterNot { it.belongingId == value.belongingId && it.day == value.day } + value
    }
    override suspend fun deleteValue(value: BelongingValue) { values.value = values.value.filterNot { it.id == value.id } }
}
