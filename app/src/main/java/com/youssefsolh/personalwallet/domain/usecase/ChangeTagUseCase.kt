package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.joining
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.tidyTag
import com.youssefsolh.personalwallet.domain.util.withTagRenamed
import com.youssefsolh.personalwallet.domain.util.withoutTag
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Changes a tag in every transaction at once. The transactions themselves stay, whatever happens to their tags. Each
 * change returns what it takes to [undo] it.
 */
class ChangeTagUseCase @Inject constructor(
    private val tagRepository: TagRepository,
    private val transactionRunner: TransactionRunner
) {
    /** With the name of another tag, the two become one, written the way that one is. */
    suspend fun rename(tag: String, newName: String): Result<List<TagChange>> = resultOf {
        val tidy = newName.tidyTag()
        require(tidy.isNotEmpty()) { "A tag needs a name" }
        transactionRunner.runInTransaction {
            val name = tagRepository.observeTags().first().joining(tag, tidy)?.name ?: tidy
            changeAll { it.withTagRenamed(tag, name) }
        }
    }

    suspend fun delete(tag: String): Result<List<TagChange>> = resultOf {
        transactionRunner.runInTransaction { changeAll { it.withoutTag(tag) } }
    }

    /** What has been given other tags since then is left alone. */
    suspend fun undo(changes: List<TagChange>): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            tagRepository.change(changes.map { it.copy(before = it.after, after = it.before) })
        }
    }

    private suspend fun changeAll(change: (List<String>) -> List<String>): List<TagChange> {
        val changes = tagRepository.getTagsOfTransactions()
            .map { (id, tags) -> TagChange(id, tags, change(tags)) }
            .filter { it.before != it.after }
        tagRepository.change(changes)
        return changes
    }
}
