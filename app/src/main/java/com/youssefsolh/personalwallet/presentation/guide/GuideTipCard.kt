package com.youssefsolh.personalwallet.presentation.guide

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import kotlinx.coroutines.delay

/** The tips that are still to be shown, and what to do when one was read. */
class GuideTips(val open: Set<GuideTip>, val onRead: (GuideTip) -> Unit)

/** Null where there is no guide. */
val LocalGuideTips = staticCompositionLocalOf<GuideTips?> { null }

@StringRes
private fun GuideTip.text(): Int = when (this) {
    GuideTip.REPORTS -> R.string.guide_tip_reports
    GuideTip.PLANNING -> R.string.guide_tip_planning
    GuideTip.BACKUP -> R.string.guide_tip_backup
}

/**
 * What the page is good for, in a sentence or two, for someone who sees it for the first time. It stays while the
 * page is open and does not come back.
 */
@Composable
fun GuideTipCard(tip: GuideTip, modifier: Modifier = Modifier) {
    val tips = LocalGuideTips.current ?: return
    var isShown by rememberSaveable { mutableStateOf(false) }
    var isClosed by rememberSaveable { mutableStateOf(false) }
    if (isClosed || (!isShown && tip !in tips.open)) return
    LaunchedEffect(tip) {
        isShown = true
        delay(TIME_TO_READ_MS)
        tips.onRead(tip)
    }
    GuideTipContent(
        tip = tip,
        onClose = {
            isClosed = true
            tips.onRead(tip)
        },
        modifier = modifier
    )
}

@Composable
fun GuideTipContent(tip: GuideTip, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        Row(modifier = Modifier.padding(start = 16.dp)) {
            Text(
                text = stringResource(tip.text()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp)
            )
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_notice_close))
            }
        }
    }
}

/** Whoever only passes by has not read it. */
private const val TIME_TO_READ_MS = 3000L
