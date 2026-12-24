package com.youssefsolh.personalwallet.presentation.people

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.StatementPictures
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the screen for a statement can ask for. */
class StatementActions(
    val onAsPictureChanged: (Boolean) -> Unit = {},
    val onWithSettledChanged: (Boolean) -> Unit = {},
    val onWithDescriptionsChanged: (Boolean) -> Unit = {},
    val onSend: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** The statement as a picture. */
sealed interface StatementPicture {
    data object Painting : StatementPicture
    data class Ready(val image: ImageBitmap) : StatementPicture

    /** There is not enough memory for it. */
    data object Failed : StatementPicture
}

/** Shows the statement for the person of this [name] exactly as it will be sent, and sends it. */
@Composable
fun StatementScreen(name: String, onNavigateBack: () -> Unit, viewModel: StatementViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(name) { viewModel.start(name) }

    // Made anew when the language changes meanwhile
    val words = remember(context, LocalConfiguration.current, state.units) { StatementWords(context, state.units) }
    val statement = state.statement
    val lines = remember(words, statement) { statement?.let(words::linesOf).orEmpty() }
    val text = remember(words, lines) { words.textOf(lines) }
    val picture by produceState<Pair<List<StatementLine>, Bitmap?>?>(null, lines, state.asPicture) {
        if (state.asPicture && lines.isNotEmpty() && value?.first != lines) {
            value = lines to withContext(Dispatchers.Default) { paint(lines, words.isRightToLeft) }
        }
    }
    val painted = picture?.takeIf { it.first == lines }

    val title = stringResource(R.string.statement_title, state.name)
    LaunchedEffect(state.readyPicture) {
        val address = state.readyPicture ?: return@LaunchedEffect
        viewModel.onPictureShared()
        context.send(pictureRequest(address), title)
    }
    StatementContent(
        state = state,
        text = text,
        picture = when {
            painted == null -> StatementPicture.Painting
            else -> painted.second?.let { StatementPicture.Ready(it.asImageBitmap()) } ?: StatementPicture.Failed
        },
        actions = StatementActions(
            onAsPictureChanged = viewModel::onAsPictureChanged,
            onWithSettledChanged = viewModel::onWithSettledChanged,
            onWithDescriptionsChanged = viewModel::onWithDescriptionsChanged,
            onSend = {
                if (state.asPicture) painted?.second?.let(viewModel::preparePicture) else context.send(textRequest(text), title)
            },
            onMessageShown = viewModel::clearMessage
        ),
        onNavigateBack = onNavigateBack
    )
}

private fun paint(lines: List<StatementLine>, isRightToLeft: Boolean): Bitmap? = try {
    resultOf { StatementPainter.paint(lines, isRightToLeft) }.onFailure { Log.w(TAG, "Drawing a statement failed", it) }.getOrNull()
} catch (e: OutOfMemoryError) {
    Log.w(TAG, "There is no room for the picture", e)
    null
}

private const val TAG = "StatementScreen"

private fun textRequest(text: String): Intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

/** Only the app that is chosen gets access, and only to this picture. */
private fun pictureRequest(address: Uri): Intent = Intent(Intent.ACTION_SEND)
    .setType(StatementPictures.MIME_TYPE)
    .putExtra(Intent.EXTRA_STREAM, address)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    .apply { clipData = ClipData.newRawUri(null, address) }

/** Leaves the choice of the app to the user. [title] is the subject when that is a mail app. */
private fun Context.send(request: Intent, title: String) {
    try {
        startActivity(Intent.createChooser(request.putExtra(Intent.EXTRA_SUBJECT, title), title))
        // The user comes back from there, so there is no reason to lock the app at once
        AppLock.expectReturn()
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No app to send with", e)
    }
}

/** The screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementContent(
    state: StatementUiState,
    text: String,
    picture: StatementPicture,
    actions: StatementActions,
    onNavigateBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    val isShown = !state.isLoading && state.loadError == null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(R.string.statement_title, state.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        bottomBar = {
            // Always in reach, however long the statement is
            if (isShown) {
                Button(
                    onClick = actions.onSend,
                    enabled = !state.isPreparing && (!state.asPicture || picture is StatementPicture.Ready),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .inTheMiddle()
                        .padding(16.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.statement_share), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(message = state.loadError.asString(), modifier = Modifier.padding(padding))

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .inTheMiddle()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FormSelector(state.asPicture, actions.onAsPictureChanged)
                Column {
                    if (state.hasSettled) {
                        SwitchRow(
                            title = stringResource(R.string.statement_with_settled),
                            subtitle = stringResource(R.string.statement_with_settled_hint),
                            checked = state.withSettled,
                            onCheckedChange = actions.onWithSettledChanged
                        )
                    }
                    if (state.hasDescriptions) {
                        SwitchRow(
                            title = stringResource(R.string.statement_with_descriptions),
                            subtitle = stringResource(R.string.statement_with_descriptions_hint),
                            checked = state.withDescriptions,
                            onCheckedChange = actions.onWithDescriptionsChanged
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.statement_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    if (state.asPicture) PicturePreview(picture, text) else TextPreview(text)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormSelector(asPicture: Boolean, onChanged: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        listOf(false, true).forEachIndexed { index, isPicture ->
            SegmentedButton(
                selected = isPicture == asPicture,
                onClick = { onChanged(isPicture) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2)
            ) {
                Text(stringResource(if (isPicture) R.string.statement_as_picture else R.string.statement_as_text))
            }
        }
    }
}

@Composable
private fun TextPreview(text: String) {
    SelectionContainer {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            // Every line in the direction that a messenger gives it
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
        )
    }
}

/** The picture that is sent, not a likeness of it. Screen readers get the text. */
@Composable
private fun PicturePreview(picture: StatementPicture, text: String) = when (picture) {
    StatementPicture.Painting -> Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) { CircularProgressIndicator() }

    StatementPicture.Failed -> InlineError(uiText(R.string.statement_picture_failed), Modifier.padding(16.dp))

    is StatementPicture.Ready -> Image(
        bitmap = picture.image,
        contentDescription = text,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth()
    )
}
