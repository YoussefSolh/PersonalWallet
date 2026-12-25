package com.youssefsolh.personalwallet.presentation.navigation

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.ListLines
import com.youssefsolh.personalwallet.presentation.ui.common.LocalListLines
import com.youssefsolh.personalwallet.presentation.ui.common.LocalOpenForm
import com.youssefsolh.personalwallet.presentation.ui.common.OpenForm
import java.lang.ref.WeakReference

/*
 * Two panes in a wide window: a list, and beside it whatever is opened from it.
 *
 * There is one back stack, the same as in a narrow window. A list that is on it stands at the start side, and
 * the pages above it are drawn beside it instead of over it. So nothing has to be moved when a phone is folded
 * or a tablet is turned: every page keeps its view model, its form and its place in the stack, and Back closes
 * the pages beside the list one by one and then the list.
 */

/** From this width on, which tablets held sideways and large tablets have. A phone turned sideways can have it, too. */
private val TWO_PANES = 840.dp

@Composable
@ReadOnlyComposable
fun hasTwoPanes(): Boolean = LocalWindowInfo.current.containerDpSize.width >= TWO_PANES

/** At least as wide as a phone, and in a large window a little wider. */
private fun listWidth(window: Dp): Dp = (window * 0.36f).coerceIn(360.dp, 440.dp)

/** What a list is drawn in. Its way on from one of its lines is another one than that of a page without panes. */
class ListPaneScope internal constructor(private val panes: Panes) {

    /**
     * Stands in the place of the function with the same name for every page of a list. What is open beside
     * the list is closed first, and a form is asked before that. Without panes it is the same function.
     */
    fun NavHostController.from(entry: NavBackStackEntry, go: NavHostController.() -> Unit) = panes.goOn(this, entry, go)
}

internal typealias ListPage = @Composable ListPaneScope.(NavBackStackEntry) -> Unit

/** The lists of the app that have their details beside them, and what they need to stand there. */
class Panes internal constructor(private val navController: NavHostController, private val holder: SaveableStateHolder) {

    private class PaneList(val find: () -> NavBackStackEntry, val page: ListPage, val onlyAlone: Boolean)

    private val lists = mutableListOf<PaneList>()
    private val scope = ListPaneScope(this)
    internal val form = OpenForm()

    /** The line that is being tapped. */
    private var tapped: String? = null

    /** The same content wherever a list is drawn, so that it can change its place with everything in it. */
    private val contents = HashMap<String, @Composable (NavBackStackEntry, LifecycleOwner, String?) -> Unit>()

    internal fun add(onlyAlone: Boolean, page: ListPage, find: () -> NavBackStackEntry) {
        lists += PaneList(find, page, onlyAlone)
    }

    /** The graph is built again with other lists in it. */
    internal fun clear() = lists.clear()

    /**
     * The list that what is open now belongs to: the uppermost one. Two of them are only open together when the
     * debts were opened from another list, and those are the last to be added. One that is [PaneList.onlyAlone]
     * counts only without another one.
     */
    internal fun findOpen(): NavBackStackEntry? =
        lists.asReversed().sortedBy { it.onlyAlone }.firstNotNullOfOrNull { it.entry() }

    /** Navigation has no other way to ask whether a page is on the back stack. */
    private fun PaneList.entry(): NavBackStackEntry? = try {
        find()
    } catch (_: IllegalArgumentException) {
        null
    }

    internal fun hasOtherList(): Boolean = lists.any { !it.onlyAlone && it.entry() != null }

    internal fun goOn(navController: NavHostController, entry: NavBackStackEntry, go: NavHostController.() -> Unit) {
        val line = tapped
        val top = navController.currentBackStackEntry
        val goOn = {
            entry.savedStateHandle[OPEN_LINE] = line
            navController.go()
        }
        when {
            top?.id == entry.id -> goOn()

            // It is drawn beside the page on top, and not sliding out
            beside?.id == entry.id -> form.leave {
                navController.popBackStack(entry.destination.id, inclusive = false)
                if (navController.currentBackStackEntry?.id == entry.id) goOn()
            }
        }
    }

    /** The list that is at the side now. */
    internal var beside: NavBackStackEntry? = null

    @Composable
    internal fun Show(entry: NavBackStackEntry, page: ListPage, lifecycleOwner: LifecycleOwner, openLine: String?) {
        val content = contents.getOrPut(entry.id) {
            movableContentOf { shown: NavBackStackEntry, lifecycle: LifecycleOwner, line: String? ->
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides shown,
                    LocalSavedStateRegistryOwner provides shown,
                    LocalLifecycleOwner provides lifecycle,
                    LocalListLines provides remember(line) { ListLines(line) { tapped = it } }
                ) {
                    ForgetWithEntry(shown)
                    holder.SaveableStateProvider(shown.id) { scope.page(shown) }
                }
            }
        }
        content(entry, lifecycleOwner, openLine)
    }

    @Composable
    internal fun ShowBeside(entry: NavBackStackEntry, top: NavBackStackEntry?) {
        val page = lists.first { it.entry()?.id == entry.id }.page
        val line by entry.savedStateHandle.getStateFlow<String?>(OPEN_LINE, null).collectAsState()
        Show(entry, page, rememberListLifecycle(top), line.takeIf { top?.id != entry.id })
    }

    /** What the list has saved goes when it is closed for good, as the library does it for its own pages. */
    @Composable
    private fun ForgetWithEntry(entry: NavBackStackEntry) {
        val memory: ListMemory = viewModel(entry)
        SideEffect {
            memory.forget = WeakReference(holder) to entry.id
        }
    }

    private companion object {
        const val OPEN_LINE = "open_line"
    }
}

/** Is cleared when the list has left the back stack and is not kept for a tab either. */
internal class ListMemory : ViewModel() {
    var forget: Pair<WeakReference<SaveableStateHolder>, String>? = null

    override fun onCleared() {
        forget?.let { (holder, id) -> holder.get()?.removeState(id) }
    }
}

/**
 * The time of life of a list at the side. The navigation takes it for covered as long as something is open
 * beside it. It lives as long as the window does instead, and each time another page is on top it comes to the
 * front anew: what was changed there may have to be read again, as after a way back to it.
 */
private class ListLifecycle : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
    var hasBegun = false
}

@Composable
private fun rememberListLifecycle(top: NavBackStackEntry?): LifecycleOwner {
    val window = LocalLifecycleOwner.current
    val list = remember(window) { ListLifecycle() }
    DisposableEffect(window, list) {
        val observer = LifecycleEventObserver { _, event -> list.lifecycle.handleLifecycleEvent(event) }
        window.lifecycle.addObserver(observer)
        onDispose { window.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(top?.id) {
        if (list.hasBegun && list.lifecycle.currentState == Lifecycle.State.RESUMED) {
            list.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            list.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        list.hasBegun = true
    }
    return list
}

@Composable
internal fun rememberPanes(navController: NavHostController): Panes {
    val holder = rememberSaveableStateHolder()
    return remember(navController, holder) { Panes(navController, holder) }
}

/** How the window is divided at the moment. */
internal class PaneState(val isWide: Boolean)

internal val LocalPaneState = staticCompositionLocalOf<PaneState?> { null }

/**
 * A page that is a list, as `composable` adds any other one. In a wide window it stands at the side, and in
 * its place is the room for what will be opened. With [onlyAlone] that is so unless another list is there already.
 */
internal inline fun <reified T : Any> NavGraphBuilder.listPage(
    panes: Panes,
    navController: NavHostController,
    onlyAlone: Boolean = false,
    noinline page: ListPage
) {
    panes.add(onlyAlone, page) { navController.getBackStackEntry<T>() }
    composable<T> { entry -> ListInItsPlace(entry, panes, onlyAlone, page) }
}

@Composable
internal fun ListInItsPlace(
    entry: NavBackStackEntry,
    panes: Panes,
    onlyAlone: Boolean,
    page: ListPage
) {
    // Not asked again while it fades out: by then the other list may have gone
    val isAlone = remember(entry.id) { !onlyAlone || !panes.hasOtherList() }
    if (LocalPaneState.current?.isWide == true && isAlone) {
        NothingOpen()
    } else {
        panes.Show(entry, page, LocalLifecycleOwner.current, openLine = null)
    }
}

@Composable
private fun NothingOpen() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.panes_nothing_open),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp).widthIn(max = 320.dp)
        )
    }
}

/**
 * The room for all pages, with the [list] at the side when there is one. [pages] stay the same when a list
 * comes or goes. Screen readers and the Tab key go through the list first and then through what is beside it.
 */
@Composable
internal fun PanesRow(
    panes: Panes,
    list: NavBackStackEntry?,
    top: NavBackStackEntry?,
    modifier: Modifier = Modifier,
    pages: @Composable () -> Unit
) {
    // Read when a line is tapped, which is after this
    SideEffect { panes.beside = list }
    Row(modifier = modifier) {
        if (list != null) {
            Box(
                modifier = Modifier
                    .width(listWidth(LocalWindowInfo.current.containerDpSize.width))
                    .fillMaxHeight()
                    .consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.End))
                    .semantics { isTraversalGroup = true }
                    .focusGroup()
            ) { panes.ShowBeside(list, top) }
            VerticalDivider()
        }
        CompositionLocalProvider(LocalOpenForm provides panes.form.takeIf { list != null }) {
            val besideList = if (list != null) WindowInsets.systemBars.only(WindowInsetsSides.Start) else WindowInsets(0, 0, 0, 0)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .consumeWindowInsets(besideList)
                    .semantics { isTraversalGroup = list != null }
                    .focusGroup()
            ) { pages() }
        }
    }
}
