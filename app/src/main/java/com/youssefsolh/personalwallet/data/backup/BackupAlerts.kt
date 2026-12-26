package com.youssefsolh.personalwallet.data.backup

import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.util.BackupHealthRule
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** Backups that are missing, old, or that the app can't make by itself any more. */
class BackupAlerts @Inject constructor(private val watch: BackupWatch) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = combine(watch.health(), watch.use()) { health, use ->
        val moment = now()
        listOfNotNull(
            health.warning?.takeIf { BackupHealthRule.isWorthANotice(it, use, closedAt = null, now = moment) }?.let { warning ->
                Alert("backup/${warning.reason}", LocalDays.number(moment), Alert.Subject.Backup(warning))
            }
        )
    }.distinctUntilChanged()

    private val BackupWarning.reason: String
        get() = when (this) {
            BackupWarning.DamagedFile -> "damaged"
            BackupWarning.None -> "none"
            is BackupWarning.Old -> "old/$madeAt"
            is BackupWarning.NotWorking -> "not_working/$place/$since"
        }
}
