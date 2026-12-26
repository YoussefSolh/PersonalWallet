package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.LocalGuideTargets
import com.youssefsolh.personalwallet.presentation.guide.guideTarget

/** The button that saves a form. [shortText] is for the top bar, where there is little room. */
class FormButton(
    val text: String,
    val onClick: () -> Unit,
    val isBusy: Boolean = false,
    val shortText: String? = null,
    /** Whether it has done its work. The page closes then. */
    val isSaved: Boolean = false,
    /** What a tour calls it. */
    val target: GuideTarget? = null,
    /** What it does goes on when the page is closed, so nobody has to stay for it. */
    val goesOnAlone: Boolean = false
)

/** The fields of a [FormPage]. */
class FormScope internal constructor(
    column: ColumnScope,
    /** For the Done key in the last field, when nothing else follows it. */
    val onSave: () -> Unit
) : ColumnScope by column

/**
 * The page of a form: its title, the way back, the fields, and the button that saves them. In a wide
 * window the fields stay in the middle.
 *
 * Where there is little height, on a phone held sideways or in a split screen, the keyboard leaves
 * room for one field. There the button is in the top bar, which the keyboard never covers.
 *
 * After a try to save, the first field that something is wrong with comes into view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormPage(
    title: String,
    onNavigateBack: () -> Unit,
    button: FormButton,
    messages: SnackbarHostState,
    isLoading: Boolean = false,
    /** Why there is no form. */
    loadError: UiText? = null,
    /** What to show as long as the form makes no sense, for example because there is no wallet yet. */
    insteadOfForm: (@Composable (Modifier) -> Unit)? = null,
    spacing: Dp = 8.dp,
    actions: @Composable RowScope.() -> Unit = {},
    belowButton: @Composable ColumnScope.() -> Unit = {},
    fields: @Composable FormScope.() -> Unit
) {
    val problems = remember { FormProblems() }
    val guide = LocalGuideTargets.current
    val marked = if (button.target == null) Modifier else Modifier.guideTarget(button.target, done = true.takeIf { button.isSaved })
    val onSave = {
        problems.onTryToSave()
        guide?.onTriedToSave()
        button.onClick()
    }
    val leave = stayWhileSaving(button.isBusy && !button.goesOnAlone, onNavigateBack)
    val hasForm = loadError == null && !isLoading && insteadOfForm == null
    val isLow = isWindowLow()
    if (!isLoading && button.target != null) GuideReady(remember(button.target) { GuidePlace.entries.filter { it.save == button.target } })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(title) },
                navigationIcon = { BackButton(leave) },
                actions = {
                    actions()
                    if (hasForm && isLow) {
                        SaveButton(
                            onClick = onSave,
                            busy = button.isBusy,
                            modifier = Modifier.padding(horizontal = 8.dp).then(marked),
                            text = button.shortText ?: stringResource(R.string.action_save)
                        )
                    }
                },
                expandedHeight = formBarHeight()
            )
        },
        // Above the keyboard. The scaffold has made room for the navigation bar already
        snackbarHost = { SnackbarHost(messages, Modifier.consumeWindowInsets(WindowInsets.navigationBars).imePadding()) }
    ) { padding ->
        when {
            loadError != null -> ErrorState(message = loadError.asString(), modifier = Modifier.padding(padding))

            isLoading -> LoadingState(Modifier.padding(padding))

            insteadOfForm != null -> insteadOfForm(Modifier.padding(padding).verticalScroll(rememberScrollState()))

            else -> CompositionLocalProvider(LocalFormProblems provides problems) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .inTheMiddle(FORM_WIDTH)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing)
                ) {
                    FormScope(this, onSave).fields()
                    if (!isLow) {
                        SubmitButton(
                            text = button.text,
                            onClick = onSave,
                            busy = button.isBusy,
                            modifier = Modifier.padding(top = 8.dp).then(marked)
                        )
                    }
                    belowButton()
                }
            }
        }
    }
}

/** How high the top bar of a form is: where there is little height, every line counts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@ReadOnlyComposable
fun formBarHeight(): Dp =
    if (isWindowLow() && LocalDensity.current.fontScale <= LOW_BAR_TEXT) LOW_BAR else TopAppBarDefaults.TopAppBarExpandedHeight

private val LOW_BAR = 48.dp

/** Larger text does not fit into it. */
private const val LOW_BAR_TEXT = 1.3f
