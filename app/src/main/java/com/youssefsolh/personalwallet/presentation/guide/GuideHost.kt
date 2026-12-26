package com.youssefsolh.personalwallet.presentation.guide

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.backup.RestoreBackupRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.openTab
import com.youssefsolh.personalwallet.presentation.start.isBeforeHome
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/**
 * The guide over all pages of the app: the tour that is running, or the question whether to begin one. It belongs
 * inside the app's own frame, which is not there while the app is locked, starts or could not open its data.
 */
@Composable
internal fun GuideHost(viewModel: GuideViewModel, targets: GuideTargets, navController: NavHostController, destination: NavDestination?) {
    // Nothing to show anything on yet
    if (destination == null || destination.isLeftAlone) return
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val isOfferOpen by viewModel.isOfferOpen.collectAsStateWithLifecycle()
    val place = GuidePlace.of(destination)
    val running = progress
    when {
        running != null -> RunningTour(running, place, destination, viewModel, targets, navController)

        // Not before Home has something on it
        isOfferOpen && place == GuidePlace.HOME && targets.isReady(place) -> GuideSheet(
            title = stringResource(R.string.guide_offer_title),
            text = stringResource(R.string.guide_offer_text),
            yes = R.string.guide_offer_yes,
            onYes = { viewModel.start(GuideTour.FIRST_STEPS) },
            no = R.string.guide_offer_later,
            onNo = viewModel::onLater,
            isQuestion = true
        )
    }
}

/** Nothing may lie over a restore: it asks and tells things of its own. */
private val NavDestination.isLeftAlone: Boolean get() = isBeforeHome || hasRoute<RestoreBackupRoute>()

@Composable
private fun RunningTour(
    progress: GuideProgress,
    place: GuidePlace?,
    destination: NavDestination,
    viewModel: GuideViewModel,
    targets: GuideTargets,
    navController: NavHostController
) {
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val move = progress.move
    val moveKey = Triple(progress.tour, progress.stepIndex, progress.moveIndex)
    val isHere = place == move.place

    LaunchedEffect(progress.tour, progress.stepIndex) {
        // The step before may have saved the same kind of form
        progress.step.moves.mapNotNull { it.place.save }.distinct().forEach(targets::forgetDone)
    }
    LaunchedEffect(destination.id, moveKey) {
        val save = progress.step.moves.lastOrNull { it.action == GuideAction.SAVE }?.target
        viewModel.arrivedAt(place, isSaved = save != null && targets.doneAt(save) != null)
    }

    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    // The page could not be opened, usually because a form has asked and the user stays on it
    var isKept by remember(moveKey, isHere) { mutableStateOf(false) }
    LaunchedEffect(moveKey, isHere, progress.opens) {
        if (isHere || !progress.opens) return@LaunchedEffect
        isKept = false
        // A form is closed the way the user would do it, so that it can ask about what was entered
        if (place?.isForm == true) back?.onBackPressed()
        if (place?.isForm != true || navController.currentDestination?.id != destination.id) navController.goTo(move.place)
        delay(PATIENCE_MS)
        isKept = true
    }

    // What the move points at has been found and can be seen
    var isReady by remember(moveKey, isHere) { mutableStateOf(false) }
    LaunchedEffect(moveKey, isHere) {
        targets.want(move.target.takeIf { isHere })
        if (!isHere) return@LaunchedEffect
        if (move.target != null && !targets.waitFor(move.target, move.place)) {
            viewModel.withoutTarget()
            return@LaunchedEffect
        }
        isReady = true
        viewModel.onShown()
        if (move.target != null) {
            // What is there can go, for example when all transactions are deleted on another page
            while (true) {
                snapshotFlow { targets.isThere(move.target) }.first { !it }
                isReady = false
                snapshotFlow { targets.isPaused }.first { !it }
                if (!targets.waitFor(move.target, move.place, tries = if (move.action == GuideAction.CHOOSE) FEW_TRIES else TRIES)) break
                isReady = true
            }
            if (move.action == GuideAction.CHOOSE) viewModel.next() else viewModel.withoutTarget()
        }
    }
    GoOnWhenDone(progress, moveKey, isReady, targets, viewModel)
    // The form could not be saved, and shows why. Then the tour steps aside until the user has dealt with it
    var isStuck by remember(moveKey, isHere) { mutableStateOf(false) }
    LaunchedEffect(moveKey, isHere) {
        if (!isHere || move.action != GuideAction.SAVE) return@LaunchedEffect
        snapshotFlow { targets.triesToSave }.drop(1).first()
        delay(PATIENCE_MS)
        isStuck = true
    }

    if (isHere) {
        if (!isReady || isStuck) return
        val bounds = targets.bounds
        if (move.target != null && bounds == null) return
        GuideOverlay(
            bubble = GuideBubble(
                text = stringResource(move.text, *move.names.map { stringResource(it) }.toTypedArray()),
                step = progress.count(facts).takeIf { it > 1 }
                    ?.let { stringResource(R.string.guide_step, progress.number(facts), it) },
                action = move.action,
                isEnd = progress.isEnd(facts),
                canGoOn = !move.isNeeded || (move.target != null && targets.doneAt(move.target) != null),
                hasNotNow = move.action !in NEXT_IS_ENOUGH || !progress.isLastMove(),
                key = progress.asKey()
            ),
            target = bounds,
            actions = GuideBubbleActions(viewModel::next, viewModel::nextStep, viewModel::end)
        )
        BringIntoView(move.target, targets, canBeScrolled = move.action in SCROLLED_BY_THE_USER)
    } else if (place?.isForm == true || targets.isPaused) {
        // Nothing may lie over the button that saves it. Closed, it leads back by itself
        return
    } else if (!progress.opens || isKept) {
        GuideSheet(
            title = null,
            text = stringResource(R.string.guide_waits),
            yes = R.string.guide_go_on,
            onYes = viewModel::goOn,
            no = R.string.guide_stop,
            onNo = viewModel::end,
            isQuestion = false
        )
    }
}

/** After their last move "Next" does the same as "Not now". */
private val NEXT_IS_ENOUGH = setOf(GuideAction.LOOK, GuideAction.TRY)

/** Keeps its value in the saved state of the screen, so it is a text. */
private fun GuideProgress.asKey(): String = "${tour.name}/$stepIndex/$moveIndex"

/** What was chosen when a move began. It stays that, also when the user goes to a page with more to choose from and comes back. */
private class BeforeTheMove(var isKnown: Boolean = false, var done: Any? = null)

/** Goes on as soon as the user has done what the move asks for. What opens or closes a page is seen by the page. */
@Composable
private fun GoOnWhenDone(progress: GuideProgress, key: Any, isReady: Boolean, targets: GuideTargets, viewModel: GuideViewModel) {
    val target = progress.move.target ?: return
    val current by rememberUpdatedState(viewModel)
    val before = remember(key) { BeforeTheMove() }
    LaunchedEffect(key, isReady) {
        if (!isReady) return@LaunchedEffect
        if (!before.isKnown) {
            before.isKnown = true
            before.done = targets.doneAt(target)
        }
        when (progress.move.action) {
            GuideAction.CHOOSE -> {
                snapshotFlow { targets.doneAt(target) }.first { it != null && it != before.done }
                current.next()
            }
            GuideAction.FILL -> {
                snapshotFlow { targets.timesLeft }.drop(1).first {
                    // Two fields can belong together, and between them the focus is nowhere for a moment
                    delay(FOCUS_MOVES_MS)
                    !targets.hasFocus(target)
                }
                current.next()
            }
            else -> Unit
        }
    }
}

/** Places in which the user can scroll. Whoever does wants to see another part of them, and is left alone until nothing is in sight. */
private val SCROLLED_BY_THE_USER = setOf(GuideAction.FILL, GuideAction.CHOOSE, GuideAction.TRY)

/**
 * Again whenever there is more or less room, because the phone was turned or the keyboard has come or gone, and when the
 * page has grown and pushed it away: under the dark layer nobody could scroll back to it.
 */
@OptIn(FlowPreview::class)
@Composable
private fun BringIntoView(target: GuideTarget?, targets: GuideTargets, canBeScrolled: Boolean) {
    if (target == null) return
    val window = rememberUpdatedState(LocalWindowInfo.current.containerSize)
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(target, keyboard, density, canBeScrolled) {
        targets.bringIntoView(target)
        snapshotFlow {
            val isLost = targets.sight == GuideTargets.Sight.NONE || (!canBeScrolled && targets.sight == GuideTargets.Sight.PART)
            Triple(window.value, keyboard.getBottom(density), isLost && false)
        }.debounce(KEYBOARD_COMES_MS).collect { targets.bringIntoView(target) }
    }
}

/**
 * Something is only missing when the page has its data and still does not show it for a moment. A slow phone may take long
 * for that, but not for ever. A list is searched once at the beginning and once at the end.
 */
private suspend fun GuideTargets.waitFor(target: GuideTarget, place: GuidePlace, tries: Int = TRIES): Boolean {
    var attempt = 0
    repeat(MOST_TRIES) {
        // The page before can still be there while it fades out, so it begins again when it is not ready any more
        attempt = if (isReady(place)) attempt + 1 else 0
        if (find(target, inList = attempt == FIRST_SEARCH || attempt == tries)) return true
        if (attempt >= tries) return false
        delay(PATIENCE_MS / TRIES)
    }
    return false
}

private const val PATIENCE_MS = 1000L
private const val TRIES = 10
private const val FEW_TRIES = 2

/** Fifteen seconds. Until then nothing of the tour lies over the page. */
private const val MOST_TRIES = 150

/** Not the very first: the list of a page that has just come has not been laid out yet. */
private const val FIRST_SEARCH = 2

/** The keyboard moves up in many small steps. */
private const val KEYBOARD_COMES_MS = 100L
private const val FOCUS_MOVES_MS = 100L

/** Opens the page. What was open in between is closed for good, as by going back. */
private fun NavHostController.goTo(place: GuidePlace) {
    val route = place.route ?: return
    if (currentDestination?.let(place.isAt) == true) return
    if (place.tab == null) {
        if (!popBackStack(route, inclusive = false)) navigate(route)
    } else {
        popBackStack(HomeRoute, inclusive = false)
        if (place != GuidePlace.HOME) openTab(place.tab)
    }
}
