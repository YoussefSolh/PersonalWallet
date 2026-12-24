package com.youssefsolh.personalwallet.presentation.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.util.BackupHealthRule
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Tells on Home that the data is in danger: there is no backup, the newest is old, or the app can't make any by itself.
 * "Not now" keeps it quiet for a week.
 */
class BackupNotice @Inject constructor(
    private val watch: BackupWatch,
    private val folder: BackupFolder,
    private val settings: DataStore<Preferences>
) : HomeNoticeSource {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    override fun observe(): Flow<HomeNotice?> = combine(
        watch.health(),
        watch.use(),
        folder.chosen,
        settings.data.map { it[CLOSED_AT] }.distinctUntilChanged()
    ) { health, use, folder, closedAt ->
        health.warning?.takeIf { BackupHealthRule.isWorthANotice(it, use, closedAt, now()) }?.toNotice(folder?.name)
    }.distinctUntilChanged()

    private fun BackupWarning.toNotice(folderName: String?): HomeNotice = when (this) {
        BackupWarning.None -> notice(
            title = uiText(R.string.notice_backup_none_title),
            text = uiText(R.string.backup_health_none_text),
            action = uiText(R.string.notice_backup_none_action)
        )
        is BackupWarning.Old -> notice(
            title = uiText(R.string.notice_backup_old_title, formatDate(madeAt)),
            text = uiText(R.string.notice_backup_old_text),
            action = uiText(R.string.backup_now)
        )
        is BackupWarning.NotWorking -> notice(
            title = uiText(R.string.notice_backup_not_working_title),
            text = reason()?.let { uiText(R.string.two_sentences, sentence(folderName), it) } ?: sentence(folderName),
            action = uiText(R.string.notice_backup_not_working_action)
        )
    }

    private fun notice(title: UiText, text: UiText, action: UiText) =
        HomeNotice(HomeNotice.Importance.DATA_AT_RISK, title, text, action, destination = BackupRoute)

    override suspend fun onDismissed() {
        settings.edit { it[CLOSED_AT] = now() }
    }

    private companion object {
        val CLOSED_AT = longPreferencesKey("backup_notice_closed_at")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupNoticeModule {
    @Binds
    @IntoSet
    abstract fun bindBackupNotice(impl: BackupNotice): HomeNoticeSource
}
