package com.youssefsolh.personalwallet.presentation.help

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading

@Composable
fun OpenSourceScreen(
    onNavigateBack: () -> Unit,
    onOpenAppLicense: () -> Unit,
    onOpenSoftware: (id: String) -> Unit,
    viewModel: OpenSourceViewModel = hiltViewModel()
) {
    val openSource by viewModel.openSource.collectAsStateWithLifecycle()
    val context = LocalContext.current
    OpenSourceContent(
        openSource = openSource,
        onNavigateBack = onNavigateBack,
        onOpenAppLicense = onOpenAppLicense,
        onOpenSoftware = onOpenSoftware,
        onOpenSourceCode = BuildConfig.SOURCE_URL.takeIf { it.isNotEmpty() }?.let { address -> { context.openPage(address) } }
    )
}

/** The licence of the app itself on top, then all software of others in it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OpenSourceContent(
    openSource: OpenSource?,
    onNavigateBack: () -> Unit,
    onOpenAppLicense: () -> Unit,
    onOpenSoftware: (id: String) -> Unit,
    onOpenSourceCode: (() -> Unit)?
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.open_source_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        if (openSource == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(stringResource(R.string.app_name))
                    Text(stringResource(R.string.open_source_app_text), style = MaterialTheme.typography.bodyLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = onOpenAppLicense) { Text(stringResource(R.string.open_source_read_license)) }
                        if (onOpenSourceCode != null) {
                            OutlinedButton(onClick = onOpenSourceCode) { Text(stringResource(R.string.open_source_code)) }
                        }
                    }
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionHeading(stringResource(R.string.open_source_others))
                    Text(stringResource(R.string.open_source_others_text), style = MaterialTheme.typography.bodyLarge)
                }
            }
            items(openSource.software, key = { it.id }) { software ->
                SoftwareRow(software, onClick = { onOpenSoftware(software.id) })
            }
        }
    }
}

@Composable
private fun SoftwareRow(software: OpenSource.Software, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = software.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = versionLine(software) + " · " + software.licenses.joinToString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun versionLine(software: OpenSource.Software): String =
    if (software.version != null) {
        stringResource(R.string.about_version, software.version)
    } else {
        stringResource(R.string.open_source_inside, software.source)
    }

/** The licences and notices of one entry of the list, or with [softwareId] null the licence of the app itself. */
@Composable
fun LicenseScreen(softwareId: String?, onNavigateBack: () -> Unit, viewModel: OpenSourceViewModel = hiltViewModel()) {
    val openSource by viewModel.openSource.collectAsStateWithLifecycle()
    LicenseContent(openSource = openSource, softwareId = softwareId, onNavigateBack = onNavigateBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseContent(openSource: OpenSource?, softwareId: String?, onNavigateBack: () -> Unit) {
    val software = remember(openSource, softwareId) { openSource?.software?.firstOrNull { it.id == softwareId } }
    val title = if (softwareId == null) stringResource(R.string.app_name) else software?.name.orEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        if (openSource == null) {
            LoadingState(Modifier.padding(padding))
            return@Scaffold
        }
        // A licence can be as long as a small book, so only the paragraphs on screen are laid out
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (software != null) {
                item {
                    Text(text = versionLine(software), style = MaterialTheme.typography.bodyMedium)
                    if (software.version != null) {
                        Text(text = software.source, style = leftToRight(MaterialTheme.typography.bodyMedium))
                    }
                }
                software.parts.forEach { part ->
                    item { SectionHeading(part.title, modifier = Modifier.padding(top = 8.dp)) }
                    items(paragraphs(openSource.textOf(part))) { Paragraph(it) }
                }
            } else if (softwareId == null) {
                items(paragraphs(openSource.textOfAppLicense)) { Paragraph(it) }
            }
        }
    }
}

private fun paragraphs(text: String): List<String> = text.split("\n\n")

@Composable
private fun Paragraph(text: String) {
    Text(text = text, style = leftToRight(MaterialTheme.typography.bodyMedium), modifier = Modifier.fillMaxWidth())
}

/** Licences are in English and stay as they are, whatever the language of the app. */
private fun leftToRight(style: TextStyle) = style.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left)
