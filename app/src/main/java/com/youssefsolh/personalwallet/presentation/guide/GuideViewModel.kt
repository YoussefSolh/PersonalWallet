package com.youssefsolh.personalwallet.presentation.guide

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.usecase.HasDueDatesUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The tour that is running, for all screens together. It only knows where the user is in the tour. It never
 * writes any of the user's data; what is entered on the way is saved by the screens, when the user taps on Save.
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class GuideViewModel @Inject constructor(
    private val memory: GuideMemory,
    private val hasDueDates: HasDueDatesUseCase,
    private val alerts: AlertStore,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _progress = MutableStateFlow(GuideProgress.ofText(savedState[PROGRESS]))
    val progress: StateFlow<GuideProgress?> = _progress.asStateFlow()

    /** Read only while a tour is running: the start of the app has better things to do. */
    val facts: StateFlow<GuideFacts> = _progress.map { it != null }.distinctUntilChanged()
        .flatMapLatest { isRunning -> if (isRunning) flow { emitAll(hasDueDates()) } else flowOf(false) }
        .map { GuideFacts(hasDueDates = it) }
        // Then the tour ends with the way to the manual
        .catch { e ->
            Log.w(TAG, "Looking for due dates failed", e)
            emit(GuideFacts())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GuideFacts())

    /** Writing it down takes a moment, and a tap in the meantime is already for the page. */
    private val isOfferAnswered = MutableStateFlow(false)
    val isOfferOpen: StateFlow<Boolean> = combine(memory.isOfferOpen, isOfferAnswered) { isOpen, isAnswered -> isOpen && !isAnswered }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val openTips: StateFlow<Set<GuideTip>> = memory.openTips.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun start(tour: GuideTour) {
        go(GuideProgress.start(tour, facts.value))
        // Whoever has found a tour does not have to be asked any more
        onLater()
    }

    fun onSetUp() {
        end()
        isOfferAnswered.value = false
        remember { memory.onSetUp() }
    }

    fun onLater() {
        isOfferAnswered.value = true
        remember { memory.onOfferAnswered() }
    }

    fun onTipRead(tip: GuideTip) = remember { memory.onTipRead(tip) }

    fun onShown() = change { it.shown() }

    fun next() = change { it.next(facts.value) }

    /** "Not now". */
    fun nextStep() {
        val asked = _progress.value?.takeIf { it.move.action == GuideAction.ASK }
        if (asked == null) {
            change { it.nextStep(facts.value) }
            return
        }
        // No reminder, so Android has nothing to ask about either. First that, because its question waits for the end of the tour
        viewModelScope.launch {
            resultOf { if (alerts.isToAsk.first()) alerts.setAsked() }.onFailure { Log.w(TAG, "Remembering the answer failed", it) }
            if (_progress.value == asked) go(asked.nextStep(facts.value))
        }
    }

    fun withoutTarget() = change { it.withoutTarget(facts.value) }

    fun arrivedAt(place: GuidePlace?, isSaved: Boolean) = change { it.arrivedAt(place, isSaved, facts.value) }

    /** After the user has gone somewhere else and wants to go on. */
    fun goOn() = change { it.again() }

    fun end() = go(null)

    private fun change(way: (GuideProgress) -> GuideProgress?) {
        _progress.value?.let { go(way(it)) }
    }

    private fun go(progress: GuideProgress?) {
        _progress.value = progress
        savedState[PROGRESS] = progress?.asText()
    }

    private fun remember(write: suspend () -> Unit) {
        viewModelScope.launch { resultOf { write() }.onFailure { Log.w(TAG, "Remembering it failed", it) } }
    }

    private companion object {
        const val TAG = "GuideViewModel"
        const val PROGRESS = "guide_progress"
    }
}
