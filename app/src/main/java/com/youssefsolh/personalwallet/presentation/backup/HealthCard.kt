package com.youssefsolh.personalwallet.presentation.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BackupHealth
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

/** The step that helps right now, on the button of the [HealthCard]. */
internal class HealthAction(val label: UiText, val onClick: () -> Unit)

/**
 * The first thing on the backup screen: one sentence that says whether the user's data would survive the loss of the
 * phone, and what to do when it would not. [isAutomatic] is whether the app makes the next backup by itself, and
 * [isOnlyOnThisPhone] whether the phone would take all its backups with it.
 */
@Composable
internal fun HealthCard(
    health: BackupHealth,
    folderName: String?,
    isOnlyOnThisPhone: Boolean,
    isAutomatic: Boolean,
    now: Long,
    enabled: Boolean,
    action: HealthAction?
) {
    val isGood = health.warning == null
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isGood) colors.secondaryContainer else colors.tertiaryContainer,
            contentColor = if (isGood) colors.onSecondaryContainer else colors.onTertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                // It changes when a backup is done
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val icon = when {
                !isGood -> Icons.Default.Warning
                isOnlyOnThisPhone -> Icons.Default.Info
                else -> Icons.Default.CheckCircle
            }
            Icon(icon, contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = headline(health, folderName, now).asString(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                details(health, folderName, isAutomatic, now).forEach { Text(it.asString()) }
                if (isOnlyOnThisPhone) Text(stringResource(R.string.backup_folder_on_device))
                if (action != null) {
                    Button(onClick = action.onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(action.label.asString(), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

private fun headline(health: BackupHealth, folderName: String?, now: Long): UiText {
    val newest = health.newest
    val madeAt = newest?.madeAt ?: return uiText(R.string.backup_health_none)
    return uiText(R.string.backup_health_last, dayName(madeAt, now), placeName(newest.place, folderName))
}

private fun details(health: BackupHealth, folderName: String?, isAutomatic: Boolean, now: Long): List<UiText> {
    val warning = health.warning
    val madeAt = health.newest?.madeAt
    val about = when {
        warning == BackupWarning.DamagedFile -> listOf(uiText(R.string.backup_health_file_damaged))
        warning == BackupWarning.None -> listOf(uiText(R.string.backup_health_none_text))
        warning is BackupWarning.Old -> listOf(uiText(R.string.notice_backup_old_text))
        warning is BackupWarning.NotWorking -> {
            val isAboutTheLast = health.newest?.place == warning.place
            listOf(if (isAboutTheLast) uiText(R.string.backup_health_not_working_since) else warning.sentence(folderName), warning.reason())
        }
        madeAt == null -> emptyList()
        health.isChangedSince -> listOf(uiText(if (isAutomatic) R.string.backup_health_changed_automatic else R.string.backup_health_changed))
        // "today" says enough
        LocalDays.number(madeAt) == LocalDays.number(now) -> emptyList()
        else -> listOf(uiText(R.string.backup_health_complete))
    }
    val photos = health.newest?.photosToCome ?: 0
    return if (photos > 0) about + uiText(R.string.backup_photos_to_come, photos) else about
}
