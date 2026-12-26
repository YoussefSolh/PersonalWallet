package com.youssefsolh.personalwallet.domain.circles

import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Whether the user saves in a group that is not over. The texts of other pages name such groups only then. */
class HasCirclesUseCase @Inject constructor(private val circles: CircleRepository) {
    operator fun invoke(): Flow<Boolean> = circles.observeAll().map { all -> all.any { !it.book().isOver } }.distinctUntilChanged()
}
