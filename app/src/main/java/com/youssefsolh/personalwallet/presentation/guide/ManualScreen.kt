package com.youssefsolh.personalwallet.presentation.guide

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.help.CrashReportRoute
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.help.ReportAndContact
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.icons.IconInShape
import kotlinx.serialization.Serializable

@Serializable
data object ManualRoute

/** With the name of the chapter. The navigation would look for an enum by the name of its class, which the release build changes. */
@Serializable
data class ManualChapterRoute(val chapter: String)

/** The manual, behind Settings > About. [onShowTour] begins a tour, which finds its way from there by itself. */
fun NavGraphBuilder.manualScreens(navController: NavHostController, onShowTour: (GuideTour) -> Unit) {
    composable<ManualRoute> { entry ->
        ManualScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onOpenChapter = { chapter -> navController.from(entry) { navigate(ManualChapterRoute(chapter.name)) } },
            onOpenReport = { navController.from(entry) { navigate(CrashReportRoute) } }
        )
    }
    composable<ManualChapterRoute> { entry ->
        val name = entry.toRoute<ManualChapterRoute>().chapter
        // Another version of the app may have kept a page that is gone
        val chapter = ManualChapter.entries.find { it.name == name } ?: ManualChapter.START
        var open by rememberSaveable { mutableStateOf(emptySet<HelpTopic>()) }
        ManualChapterContent(
            chapter = chapter,
            open = open,
            onToggle = { open = if (it in open) open - it else open + it },
            onShowTour = { tour -> navController.from(entry) { onShowTour(tour) } },
            onNavigateBack = { navController.from(entry) { popBackStack() } }
        )
    }
}

@Composable
fun ManualScreen(onNavigateBack: () -> Unit, onOpenChapter: (ManualChapter) -> Unit, onOpenReport: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(emptySet<HelpTopic>()) }
    ManualContent(
        query = query,
        onQueryChanged = { query = it },
        open = open,
        onToggle = { open = if (it in open) open - it else open + it },
        onOpenChapter = onOpenChapter,
        onNavigateBack = onNavigateBack,
        more = { ReportAndContact(Modifier.padding(16.dp), stringResource(R.string.help_more_title), onOpenReport) }
    )
}

/** The questions that make sense in the language of the screen. */
@Composable
private fun shownQuestions(): List<HelpTopic> = HelpTopic.shownIn(LocalConfiguration.current.locales[0].language)

@Composable
private fun rememberManualIndex(): ManualIndex {
    val resources = LocalResources.current
    val questions = shownQuestions()
    return remember(resources, LocalConfiguration.current) {
        fun text(id: Int, names: IntArray = intArrayOf()) = resources.getString(id, *names.map { resources.getString(it) }.toTypedArray())
        ManualIndex(
            chapters = ManualChapter.entries.associateWith { chapter ->
                listOf(text(chapter.title), text(chapter.summary)) + chapter.steps.map { text(it.text, it.names) }
            },
            questions = questions.associateWith { listOf(text(it.question), text(it.answer, it.names)) }
        )
    }
}

/** All chapters, or what was found. Drawn from its values alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualContent(
    query: String,
    onQueryChanged: (String) -> Unit,
    open: Set<HelpTopic>,
    onToggle: (HelpTopic) -> Unit,
    onOpenChapter: (ManualChapter) -> Unit,
    onNavigateBack: () -> Unit,
    more: @Composable () -> Unit = {}
) {
    val index = rememberManualIndex()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(stringResource(R.string.manual_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(bottom = 16.dp)
        ) {
            SearchField(query, onQueryChanged)
            if (query.isBlank()) {
                ManualChapter.entries.forEach { ChapterRow(it, onOpen = { onOpenChapter(it) }) }
            } else {
                val hits = remember(index, query) { index.find(query) }
                hits.chapters.forEach { ChapterRow(it, onOpen = { onOpenChapter(it) }) }
                Questions(hits.questions, open, onToggle)
                if (hits.isEmpty) {
                    Text(
                        text = stringResource(R.string.manual_nothing_found),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            more()
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChanged: (String) -> Unit) = OutlinedTextField(
    value = query,
    onValueChange = onQueryChanged,
    label = { Text(stringResource(R.string.manual_search)) },
    leadingIcon = { Icon(painterResource(R.drawable.symbol_search), contentDescription = null) },
    trailingIcon = if (query.isEmpty()) null else {
        {
            IconButton(onClick = { onQueryChanged("") }) {
                Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_clear_search))
            }
        }
    },
    singleLine = true,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
)

@Composable
private fun ChapterRow(chapter: ManualChapter, onOpen: () -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .clickable(role = Role.Button, onClick = onOpen)
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp)
) {
    IconInShape(chapter.icon, chapter.tone.colors)
    Column(modifier = Modifier.weight(1f)) {
        Text(text = stringResource(chapter.title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(chapter.summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** One chapter: what it is about in a picture, the steps, a tour on the real pages, and what people ask about it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualChapterContent(
    chapter: ManualChapter,
    open: Set<HelpTopic>,
    onToggle: (HelpTopic) -> Unit,
    onShowTour: (GuideTour) -> Unit,
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(stringResource(chapter.title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MiniPagePicture(chapter.picture, Modifier.padding(bottom = 16.dp))
            chapter.steps.forEachIndexed { index, step -> Step(index + 1, step) }
            if (chapter.tour != null) {
                Button(
                    onClick = { onShowTour(chapter.tour) },
                    modifier = Modifier.padding(16.dp).widthIn(min = 160.dp).heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.manual_show_me)) }
            }
            val shown = shownQuestions()
            val questions = chapter.questions.filter { it in shown }
            if (questions.isNotEmpty()) {
                SectionHeading(
                    stringResource(R.string.manual_questions),
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
                )
                Questions(questions, open, onToggle)
            }
        }
    }
}

@Composable
private fun Step(number: Int, step: ManualStep) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) { }
        .padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    Text(
        text = stringResource(R.string.manual_step_number, number),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary
    )
    Text(
        text = stringResource(step.text, *step.names.map { stringResource(it) }.toTypedArray()),
        style = MaterialTheme.typography.bodyLarge
    )
}

@Composable
private fun Questions(questions: List<HelpTopic>, open: Set<HelpTopic>, onToggle: (HelpTopic) -> Unit) = Column {
    questions.forEach { topic ->
        Question(topic = topic, isOpen = topic in open, onToggle = { onToggle(topic) })
        HorizontalDivider()
    }
}

@Composable
private fun Question(topic: HelpTopic, isOpen: Boolean, onToggle: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                // Tells a screen reader whether the answer is open
                .semantics {
                    if (isOpen) collapse { onToggle(); true } else expand { onToggle(); true }
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(topic.question),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(if (isOpen) R.drawable.symbol_keyboard_arrow_up else R.drawable.symbol_keyboard_arrow_down),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = isOpen) {
            val names = topic.names.map { stringResource(it) }.toTypedArray()
            Text(
                text = stringResource(topic.answer, *names),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            )
        }
    }
}
