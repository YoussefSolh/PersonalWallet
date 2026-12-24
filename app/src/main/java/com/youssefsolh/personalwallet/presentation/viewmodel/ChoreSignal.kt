package com.youssefsolh.personalwallet.presentation.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells screens that read their numbers once that the chores at the start of the app have
 * changed something: a recurring transaction was added, or a rate was updated.
 */
@Singleton
class ChoreSignal @Inject constructor() {
    private val _finished = MutableStateFlow(0)

    /** Goes up each time. */
    val finished: StateFlow<Int> = _finished.asStateFlow()

    fun onFinished() = _finished.update { it + 1 }
}
