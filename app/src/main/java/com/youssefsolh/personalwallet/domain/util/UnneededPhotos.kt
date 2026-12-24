package com.youssefsolh.personalwallet.domain.util

import kotlinx.serialization.Serializable

/** Photos in a place with backups that the newest one does not need. [backups] were there when that was found out, and may need them. */
@Serializable
data class LeftPhotos(val backups: Set<String>, val photos: Set<String>)

/**
 * Finds out which photos in a place no backup there needs any more.
 *
 * What an older backup needs is written in it, but it can be large, locked, or made by a newer version of the app. So
 * no backup is read for this. A photo that was not needed when a backup was made can only be needed by those that were
 * there before, and when they are all gone, it can go too.
 */
object UnneededPhotos {
    class Decision(val toDelete: Set<String>, val left: List<LeftPhotos>)

    /**
     * [there] are the photos in the place and [backups] the backups, [newest] among them. [needed] are the photos of
     * the newest, and [left] is what the last decision left. A backup of another phone may need any photo, so while
     * there is one ([hasOthers]) all of them stay.
     */
    fun decide(
        there: Set<String>,
        needed: Set<String>,
        backups: Set<String>,
        newest: String,
        hasOthers: Boolean,
        left: List<LeftPhotos>
    ): Decision {
        val unneeded = there - needed
        // What is needed again, after an undo for example, is not left any more
        val known = left.map { it.copy(photos = it.photos intersect unneeded) }.filter { it.photos.isNotEmpty() }
        val new = unneeded - known.flatMapTo(mutableSetOf()) { it.photos }
        val all = if (new.isEmpty()) known else known + LeftPhotos(backups - newest, new)
        // Without the newest the list of what is there can't be right
        if (hasOthers || newest !in backups) return Decision(emptySet(), all)
        val (finished, waiting) = all.partition { group -> group.backups.none { it in backups } }
        return Decision(finished.flatMapTo(mutableSetOf()) { it.photos }, waiting)
    }
}
