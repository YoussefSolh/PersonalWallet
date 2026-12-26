package com.youssefsolh.personalwallet.presentation.year

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.StatementPictures
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.people.StatementLine
import com.youssefsolh.personalwallet.presentation.people.StatementPainter
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.lock.leaving
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class YearActions(
    val onWithAmountsChanged: (Boolean) -> Unit = {},
    val onShare: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

@Composable
fun YearScreen(moment: Long, onNavigateBack: () -> Unit, viewModel: YearViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load(moment) }
    LaunchedEffect(state.readyPicture) {
        val address = state.readyPicture ?: return@LaunchedEffect
        viewModel.onPictureShared()
        // Only the app that is chosen gets access, and only to this picture
        val send = Intent(Intent.ACTION_SEND)
            .setType(StatementPictures.MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, address)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(null, address) }
        leaving { context.startActivity(Intent.createChooser(send, null)) }
    }
    YearContent(
        state = state,
        actions = YearActions(
            onWithAmountsChanged = viewModel::onWithAmountsChanged,
            onShare = {
                val review = state.review
                if (review != null) {
                    val words = YearWords(context, withAmounts = state.withAmounts && !areAmountsHidden)
                    viewModel.share { withContext(Dispatchers.Default) { paint(words.linesOf(review, state.now), words.isRightToLeft) } }
                }
            },
            onRetry = { viewModel.load(moment) },
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = onNavigateBack
    )
}

private fun paint(lines: List<StatementLine>, isRightToLeft: Boolean): Bitmap? = try {
    resultOf { StatementPainter.paint(lines, isRightToLeft) }.onFailure { Log.w(TAG, "Drawing a year failed", it) }.getOrNull()
} catch (e: OutOfMemoryError) {
    Log.w(TAG, "There is no room for the picture", e)
    null
}

private const val TAG = "YearScreen"

/** The page, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearContent(state: YearUiState, actions: YearActions, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val review = state.review
    // While amounts are hidden in the app, none leave it in a picture
    val withAmounts = state.withAmounts && !areAmountsHidden
    val words = YearWords(context, withAmounts) { amount, unit -> formatMoney(amount, unit) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(if (review == null) stringResource(R.string.year_title_short) else words.titleOf(review)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        bottomBar = {
            if (review != null) {
                Button(
                    onClick = actions.onShare,
                    enabled = !state.isPreparing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .inTheMiddle()
                        .padding(16.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(painterResource(R.drawable.symbol_share), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.year_share), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), Modifier.padding(padding), onRetry = actions.onRetry)

            state.isLoading -> LoadingState(Modifier.padding(padding))

            review == null -> EmptyState(
                icon = R.drawable.symbol_bar_chart,
                title = stringResource(R.string.reports_empty_title),
                message = stringResource(R.string.reports_empty_message),
                modifier = Modifier.padding(padding)
            )

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .inTheMiddle()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                words.untilOf(review, state.now)?.let { Note(it) }
                // Before the cards, so that nobody shares amounts without having seen the choice
                SwitchRow(
                    title = stringResource(R.string.year_with_amounts),
                    subtitle = stringResource(if (areAmountsHidden) R.string.year_amounts_hidden else R.string.year_with_amounts_hint),
                    checked = withAmounts,
                    onCheckedChange = { if (!areAmountsHidden) actions.onWithAmountsChanged(it) }
                )
                words.cardsOf(review).forEach { YearCardView(it) }
                if (review.hasConvertedAmounts && withAmounts) Note(stringResource(R.string.reports_converted_note, review.currencyCode))
                WithoutRateNote(review.withoutRate)
            }
        }
    }
}

@Composable
private fun Note(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun YearCardView(card: YearCard) = Card(modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(card.icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            SectionHeading(card.title)
        }
        card.facts.forEach { FactRow(it) }
    }
}

/** What it is and how much, next to each other, or below each other when the text is large. */
@Composable
private fun FactRow(fact: YearFact) {
    val isLarge = isTextLarge()
    // Read out as one item
    Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = fact.text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (fact.amount != null && !isLarge) Text(text = fact.amount, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
        }
        if (fact.amount != null && isLarge) Text(text = fact.amount, style = MaterialTheme.typography.titleMedium)
        fact.note?.let { Note(it) }
    }
}
