package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.TagDao
import com.youssefsolh.personalwallet.data.local.entity.tagsFromText
import com.youssefsolh.personalwallet.data.local.entity.tagsToText
import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.util.TagsInUse
import com.youssefsolh.personalwallet.domain.util.usedTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class TagRepositoryImpl @Inject constructor(
    private val dao: TagDao,
    private val owner: DataOwner
) : TagRepository {

    override suspend fun observeTags(): Flow<List<UsedTag>> =
        dao.observeTags(owner.id())
            .map { rows -> rows.map { TagsInUse(tagsFromText(it.tags), it.uses, it.lastUse) }.usedTags() }
            // Room says so after every change to a transaction, and hardly any of them is about a tag
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override suspend fun getTagsOfTransactions(): Map<String, List<String>> =
        dao.getTagsOfTransactions(owner.id()).associate { it.id to tagsFromText(it.tags) }

    override suspend fun change(changes: List<TagChange>) {
        val userId = owner.id()
        val now = System.currentTimeMillis()
        // Most transactions with a tag have the same ones, so this takes few statements
        changes.groupBy({ tagsToText(it.before) to tagsToText(it.after) }, { it.transactionId }).forEach { (texts, ids) ->
            ids.chunked(MAX_VALUES).forEach { dao.changeTags(it, before = texts.first, after = texts.second, userId, now) }
        }
    }

    private companion object {
        /** Older Androids allow 999 values in one statement. */
        const val MAX_VALUES = 900
    }
}
