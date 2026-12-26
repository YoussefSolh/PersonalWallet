package com.youssefsolh.personalwallet.presentation.ask

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionWords
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.entry.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

class AskActions(
    val onTextChanged: (String) -> Unit = {},
    val onAsk: () -> Unit = {},
    val onExample: (String) -> Unit = {},
    val onQuestionChanged: (Question) -> Unit = {},
    /** Opens what is behind the answer. */
    val onOpen: (Any) -> Unit = {}
)

/** The words of the app right now, or null in a language in which it can't be asked. */
@Composable
fun rememberAskWording(): SentenceWording? {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        val language = configuration.locales[0].language
        if (!QuestionWords.isOffered(language)) return@remember null
        val order = DateFormat.getDateFormatOrder(context)
        SentenceWording(language, monthFirst = order.indexOf('M') < order.indexOf('d')) { it.displayName(context) }
    }
}

@Composable
fun AskScreen(text: String, onNavigateBack: () -> Unit, onOpen: (Any) -> Unit, viewModel: AskViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val wording = rememberAskWording()
    // The language of the app can change while the page is open, to one in which it can't be asked
    LaunchedEffect(wording == null) { if (wording == null) onNavigateBack() else viewModel.start(text, wording) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    AskContent(
        state = state,
        actions = AskActions(
            onTextChanged = viewModel::onTextChanged,
            onAsk = { wording?.let(viewModel::onAsk) },
            onExample = { example -> wording?.let { viewModel.onExample(example, it) } },
            onQuestionChanged = viewModel::onQuestionChanged,
            onOpen = onOpen
        ),
        onNavigateBack = onNavigateBack,
        takesFocus = text.isBlank()
    )
}

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskContent(state: AskUiState, actions: AskActions, onNavigateBack: () -> Unit, takesFocus: Boolean = false) {
    Scaffold(
        topBar = {
            TopAppBar(title = { PageTitle(stringResource(R.string.ask_title)) }, navigationIcon = { BackButton(onNavigateBack) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuestionField(state.text, actions, takesFocus)
            when {
                state.error != null -> InlineError(state.error)

                state.isNotUnderstood -> NotUnderstood(actions.onExample)

                state.question != null -> {
                    AnswerCard(state.question, state.answer, state.things, actions)
                    UnderstoodParts(state.question, state.things, actions.onQuestionChanged)
                }

                state.isLoading -> ProgressRow(stringResource(R.string.state_loading))

                else -> Examples(stringResource(R.string.ask_examples), actions.onExample)
            }
        }
    }
}

@Composable
private fun QuestionField(text: String, actions: AskActions, takesFocus: Boolean) {
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takesFocus) field.requestFocus() }
    val ask = {
        focus.clearFocus()
        actions.onAsk()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = actions.onTextChanged,
            modifier = Modifier.fillMaxWidth().focusRequester(field),
            label = { Text(stringResource(R.string.ask_label)) },
            leadingIcon = { Icon(painterResource(R.drawable.symbol_search), contentDescription = null) },
            trailingIcon = if (text.isEmpty()) {
                null
            } else {
                {
                    IconButton(onClick = { actions.onTextChanged("") }) {
                        Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_clear_search))
                    }
                }
            },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) ask() })
        )
        Button(onClick = ask, enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ask_button))
        }
    }
}

@Composable
private fun NotUnderstood(onExample: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(stringResource(R.string.ask_not_understood), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.ask_not_understood_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Examples(stringResource(R.string.ask_examples), onExample)
}

/** Questions that are always understood. A tap asks them. */
internal val EXAMPLES = listOf(
    R.string.ask_example_sum, R.string.ask_example_biggest, R.string.ask_example_average, R.string.ask_example_compare, R.string.ask_example_balance
)

@Composable
private fun Examples(title: String, onExample: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeading(title)
    EXAMPLES.forEach { example ->
        val text = stringResource(example)
        QuietButton(onClick = { onExample(text) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(text = text, modifier = Modifier.weight(1f))
        }
    }
}
