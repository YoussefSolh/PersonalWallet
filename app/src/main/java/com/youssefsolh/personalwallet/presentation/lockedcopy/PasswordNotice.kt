package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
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
 * Asks on Home from time to time whether the user still knows the password for backups. And says so when no backups
 * are made any more, because the phone has lost the key for them.
 */
class PasswordNotice @Inject constructor(
    private val lock: BackupLockControl,
    private val settings: DataStore<Preferences>
) : HomeNoticeSource {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    override fun observe(): Flow<HomeNotice?> = combine(
        lock.state,
        lock.askAgainAt,
        settings.data.map { it[LOST_CLOSED_AT] }.distinctUntilChanged()
    ) { state, askAgainAt, lostClosedAt ->
        when (state) {
            BackupLockState.OFF -> null
            BackupLockState.ON -> DO_YOU_KNOW.takeIf { askAgainAt != null && isOver(askAgainAt) }
            // Another week without a backup is reason enough to say it again
            BackupLockState.NEEDS_PASSWORD -> LOST.takeIf { lostClosedAt == null || isOver(lostClosedAt + LOST_AGAIN_MS) }
        }
    }.distinctUntilChanged()

    /** Also when the clock was wrong and has been put right since, so that the time would never come. */
    private fun isOver(time: Long) = now() >= time || time - now() > LONGEST_MS

    override suspend fun onDismissed() {
        if (lock.state.first() == BackupLockState.NEEDS_PASSWORD) {
            settings.edit { it[LOST_CLOSED_AT] = now() }
        } else {
            lock.askLater()
        }
    }

    private companion object {
        val LOST_CLOSED_AT = longPreferencesKey("backup_password_lost_closed_at")
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val LOST_AGAIN_MS = 7 * DAY_MS
        const val LONGEST_MS = 366 * DAY_MS

        val DO_YOU_KNOW = HomeNotice(
            importance = HomeNotice.Importance.HINT,
            title = uiText(R.string.backup_password_notice_title),
            text = uiText(R.string.backup_password_notice_text),
            actionLabel = uiText(R.string.backup_password_notice_action),
            destination = BackupLockRoute
        )
        val LOST = HomeNotice(
            importance = HomeNotice.Importance.DATA_AT_RISK,
            title = uiText(R.string.backup_password_lost_notice_title),
            text = uiText(R.string.backup_password_lost_notice_text),
            actionLabel = uiText(R.string.backup_password_lost_notice_action),
            destination = BackupLockRoute
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PasswordNoticeModule {
    @Binds
    @IntoSet
    abstract fun passwordNotice(notice: PasswordNotice): HomeNoticeSource
}
