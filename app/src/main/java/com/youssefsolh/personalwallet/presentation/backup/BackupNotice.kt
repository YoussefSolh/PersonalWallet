package com.youssefsolh.personalwallet.presentation.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.BackupWatch
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.domain.error.DomainError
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Tells on Home that the data is in danger: there is no backup, the newest is old, or the app can't make any by itself.
 * Closed, each of these stays away for a week. Another one is a new reason, and does not wait for that.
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
        settings.data.map { it[CLOSED] to it[CLOSED_AT] }.distinctUntilChanged()
    ) { health, use, folder, (closed, closedAt) ->
        health.warning
            ?.takeIf { warning -> BackupHealthRule.isWorthANotice(warning, use, closedAt?.takeIf { closed == warning.kind }, now()) }
            ?.toNotice(folder?.name)
    }.distinctUntilChanged()

    /** Tells one reason from another. */
    private val BackupWarning.kind: String get() = when (this) {
        BackupWarning.DamagedFile -> "damaged"
        BackupWarning.None -> "none"
        is BackupWarning.Old -> "old"
        is BackupWarning.NotWorking -> "not_working_$place"
    }

    private fun BackupWarning.toNotice(folderName: String?): HomeNotice? = when (this) {
        // These two have notices of their own, which lead to where they can be solved
        BackupWarning.DamagedFile -> null
        is BackupWarning.NotWorking if problem == DomainError.BACKUP_LOCK_NEEDS_PASSWORD -> null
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
            text = uiText(R.string.two_sentences, sentence(folderName), reason()),
            action = uiText(R.string.notice_backup_not_working_action)
        )
    }

    private fun notice(title: UiText, text: UiText, action: UiText) =
        HomeNotice(HomeNotice.Importance.DATA_AT_RISK, title, text, action, destination = BackupRoute)

    override suspend fun onDismissed() {
        val warning = watch.health().first().warning ?: return
        settings.edit {
            it[CLOSED] = warning.kind
            it[CLOSED_AT] = now()
        }
    }

    private companion object {
        val CLOSED = stringPreferencesKey("backup_notice_closed")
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
