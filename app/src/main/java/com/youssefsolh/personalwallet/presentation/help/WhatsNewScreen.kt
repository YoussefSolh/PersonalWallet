package com.youssefsolh.personalwallet.presentation.help

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WhatsNewViewModel @Inject constructor(private val memory: WhatsNewMemory) : ViewModel() {
    /** Whoever has the list open knows the news, so Home does not point to them any more. */
    fun onShown() {
        viewModelScope.launch {
            resultOf { memory.markSeen() }.onFailure { Log.w("WhatsNew", "Remembering that the news were seen failed", it) }
        }
    }
}

@Composable
fun WhatsNewScreen(onNavigateBack: () -> Unit, viewModel: WhatsNewViewModel = hiltViewModel()) {
    LaunchedEffect(viewModel) { viewModel.onShown() }
    WhatsNewContent(onNavigateBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewContent(onNavigateBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(stringResource(R.string.whats_new_title)) },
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
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            val language = LocalConfiguration.current.locales[0].language
            WhatsNew.shownIn(language).forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(stringResource(R.string.about_version, entry.version))
                    stringArrayResource(entry.points).forEach { Point(it) }
                    entry.morePointsIn(language).forEach { Point(stringResource(it)) }
                }
            }
        }
    }
}

@Composable
private fun Point(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = "•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics { })
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}
