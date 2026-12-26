package com.youssefsolh.personalwallet.presentation.guide

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.bringIntoView

/**
 * What a tour can point at on the page that is open, as the screens have marked it. Without a tour nothing
 * happens here but that the places are noted.
 */
class GuideTargets {
    private val places = mutableStateMapOf<GuideTarget, GuideTargetNode>()

    /** What was entered or chosen there. It is kept when the page closes: that a form was saved is asked after that. */
    private val done = mutableStateMapOf<GuideTarget, Any>()
    private val lists = mutableStateListOf<LazyListState>()

    /** What the tour points at now. */
    private var wanted: GuideTarget? = null

    /** Where that is in the window, as far as it can be seen. */
    var bounds by mutableStateOf<Rect?>(null)
        private set

    /** How much of it is in sight. */
    var sight by mutableStateOf(Sight.NONE)
        private set

    enum class Sight { NONE, PART, WHOLE }

    /** Counts how often the user has left the place that is wanted, after writing something there. */
    var timesLeft by mutableStateOf(0)
        private set

    /** Counts the taps on the button that saves a form. */
    var triesToSave by mutableStateOf(0)
        private set

    fun onTriedToSave() {
        triesToSave++
    }

    /** Pages that lie over the marked one for a moment, such as the one with all categories. */
    private var pauses by mutableStateOf(0)
    val isPaused: Boolean get() = pauses > 0

    private val ready = mutableStateListOf<GuidePlace>()

    /** Whether the page has its data. Before that nobody can say that something is missing on it. */
    fun isReady(place: GuidePlace): Boolean = place in ready

    internal fun setReady(places: List<GuidePlace>) {
        ready += places
    }

    internal fun setClosed(places: List<GuidePlace>) = places.forEach { ready -= it }

    fun isThere(target: GuideTarget): Boolean = target in places

    fun hasFocus(target: GuideTarget): Boolean = places[target]?.hasFocus == true

    fun doneAt(target: GuideTarget): Any? = done[target]

    /** A step begins anew, whatever was saved before it. */
    fun forgetDone(target: GuideTarget) {
        done.remove(target)
    }

    fun want(target: GuideTarget?) {
        wanted = target
        bounds = null
        places[target]?.let { node -> node.coordinatesNow()?.let { onPlaced(node, it) } }
    }

    /** Looks for the target, also further down in the list of the page. False when it is nowhere. */
    suspend fun find(target: GuideTarget, inList: Boolean): Boolean {
        if (target in places) return true
        // One that was never laid out can't be scrolled
        val list = lists.lastOrNull()?.takeIf { inList && it.layoutInfo.totalItemsCount > 0 } ?: return false
        list.scrollToItem(0)
        withFrameNanos { }
        while (target !in places && list.canScrollForward) {
            // Less than a whole window, so that nothing is passed over
            list.scrollBy(list.layoutInfo.viewportSize.height * PART_OF_A_WINDOW)
            withFrameNanos { }
        }
        if (target !in places) list.scrollToItem(0)
        return target in places
    }

    /** Scrolls the page so far that the target can be seen as a whole, or as much of it as fits. */
    suspend fun bringIntoView(target: GuideTarget) {
        places[target]?.takeIf { it.isAttached }?.bringIntoView()
    }

    internal fun add(node: GuideTargetNode) {
        done.remove(node.target)
        places[node.target] = node
    }

    /** While one page fades into another with the same target, the newer one counts. */
    internal fun remove(node: GuideTargetNode) {
        if (places[node.target] !== node) return
        places.remove(node.target)
        if (wanted == node.target) bounds = null
    }

    internal fun onDone(node: GuideTargetNode, value: Any?) {
        if (places[node.target] !== node) return
        if (value == null) done.remove(node.target) else done[node.target] = value
    }

    internal fun onPlaced(node: GuideTargetNode, coordinates: LayoutCoordinates) {
        if (wanted != node.target || places[node.target] !== node) return
        val visible = coordinates.boundsInRoot()
        bounds = visible
        sight = when {
            visible.isEmpty -> Sight.NONE
            // Less than a pixel is only rounding
            visible.height < coordinates.size.height - 1 || visible.width < coordinates.size.width - 1 -> Sight.PART
            else -> Sight.WHOLE
        }
    }

    internal fun onLeft(node: GuideTargetNode) {
        if (wanted == node.target && places[node.target] === node && node.target in done) timesLeft++
    }

    internal fun pause() {
        pauses++
    }

    internal fun goOn() {
        pauses--
    }

    internal fun add(list: LazyListState) {
        lists += list
    }

    internal fun remove(list: LazyListState) {
        lists -= list
    }

    private companion object {
        const val PART_OF_A_WINDOW = 0.8f
    }
}

/** Null where there is no guide, as in a picture of a single screen. The marks do nothing then. */
val LocalGuideTargets = staticCompositionLocalOf<GuideTargets?> { null }

/**
 * Marks a place that a tour can point at. [done] is what the user has done there: the text of a field, what
 * was chosen, or true for a form that was saved; null as long as there is nothing. The tour goes on when it changes.
 */
fun Modifier.guideTarget(target: GuideTarget, done: Any? = null): Modifier = this then GuideTargetElement(target, done)

/** For a page that is a list: what a tour looks for may be further down, where nothing has been drawn yet. */
@Composable
fun GuideList(state: LazyListState) {
    val targets = LocalGuideTargets.current ?: return
    DisposableEffect(targets, state) {
        targets.add(state)
        onDispose { targets.remove(state) }
    }
}

/** For a page as soon as it has its data, or has to say that there is none. Until then a tour is patient with it. */
@Composable
fun GuideReady(places: List<GuidePlace>) {
    val targets = LocalGuideTargets.current ?: return
    DisposableEffect(targets, places) {
        targets.setReady(places)
        onDispose { targets.setClosed(places) }
    }
}

@Composable
fun GuideReady(place: GuidePlace) = GuideReady(remember(place) { listOf(place) })

/** For a page that takes the place of another one for a moment, to choose something. A tour waits as long as it is there. */
@Composable
fun GuidePause() {
    val targets = LocalGuideTargets.current ?: return
    DisposableEffect(targets) {
        targets.pause()
        onDispose { targets.goOn() }
    }
}

private data class GuideTargetElement(val target: GuideTarget, val done: Any?) : ModifierNodeElement<GuideTargetNode>() {
    override fun create() = GuideTargetNode(target, done)
    override fun update(node: GuideTargetNode) = node.update(target, done)
    override fun InspectorInfo.inspectableProperties() {
        name = "guideTarget"
        properties["target"] = target
    }
}

internal class GuideTargetNode(var target: GuideTarget, private var done: Any?) :
    Modifier.Node(),
    GlobalPositionAwareModifierNode,
    FocusEventModifierNode,
    CompositionLocalConsumerModifierNode,
    ObserverModifierNode {

    private var targets: GuideTargets? = null
    var hasFocus = false
        private set

    override fun onAttach() = findTargets()

    override fun onObservedReadsChanged() = findTargets()

    private fun findTargets() {
        targets?.remove(this)
        observeReads { targets = currentValueOf(LocalGuideTargets) }
        targets?.add(this)
        targets?.onDone(this, done)
    }

    override fun onDetach() {
        targets?.remove(this)
        targets = null
        hasFocus = false
    }

    fun update(target: GuideTarget, done: Any?) {
        if (target != this.target) {
            targets?.remove(this)
            this.target = target
            targets?.add(this)
        }
        this.done = done
        targets?.onDone(this, done)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        targets?.onPlaced(this, coordinates)
    }

    override fun onFocusEvent(focusState: FocusState) {
        val hadFocus = hasFocus
        hasFocus = focusState.hasFocus
        if (hadFocus && !hasFocus) targets?.onLeft(this)
    }

    fun coordinatesNow(): LayoutCoordinates? = if (isAttached) requireLayoutCoordinates().takeIf { it.isAttached } else null
}
