package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.help.Feature
import com.youssefsolh.personalwallet.presentation.help.Website
import com.youssefsolh.personalwallet.presentation.help.rememberPage
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

/** What the app does with the user's data, in short. The full policy is docs/PRIVACY.md; keep the two in step. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(onNavigateBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_privacy)) },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sectionsIn(LocalConfiguration.current.locales[0].language).forEach { (title, text) ->
                SectionHeading(text = stringResource(title), modifier = Modifier.padding(top = 8.dp))
                Text(text = stringResource(text), style = MaterialTheme.typography.bodyMedium)
            }
            rememberPage(Website.PRIVACY)?.let { openPolicy ->
                QuietButton(onClick = openPolicy) { Text(stringResource(R.string.privacy_full_policy)) }
            }
        }
    }
}

private val SECTIONS = listOf(
    R.string.privacy_device_title to R.string.privacy_device_text,
    R.string.privacy_reminders_title to R.string.privacy_reminders_text,
    R.string.privacy_folder_title to R.string.privacy_folder_text,
    R.string.privacy_drive_title to R.string.privacy_drive_text,
    R.string.privacy_files_title to R.string.privacy_files_text,
    R.string.privacy_photos_title to R.string.privacy_photos_text,
    R.string.privacy_receipt_title to R.string.privacy_receipt_text,
    R.string.privacy_sentence_title to R.string.privacy_sentence_text,
    R.string.ask_title to R.string.privacy_ask_text,
    R.string.privacy_statement_title to R.string.privacy_statement_text,
    R.string.privacy_rates_title to R.string.privacy_rates_text,
    R.string.privacy_nothing_title to R.string.privacy_nothing_text,
    R.string.deleted_title to R.string.privacy_deleted_text,
    R.string.privacy_kept_title to R.string.privacy_kept_text,
    R.string.privacy_delete_title to R.string.privacy_delete_text
)

/** The parts that are only there where the app offers what they are about, by their titles. */
internal val SECTIONS_OF_FEATURES = mapOf(
    R.string.privacy_sentence_title to Feature.SENTENCES,
    R.string.ask_title to Feature.QUESTIONS,
    R.string.privacy_receipt_title to Feature.RECEIPTS
)

internal fun sectionsIn(language: String, offers: (Feature, String) -> Boolean = Feature::isOffered): List<Pair<Int, Int>> =
    SECTIONS.filter { (title, _) -> SECTIONS_OF_FEATURES[title]?.let { offers(it, language) } ?: true }
