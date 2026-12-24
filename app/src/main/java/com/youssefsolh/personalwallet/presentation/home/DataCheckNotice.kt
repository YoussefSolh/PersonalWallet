package com.youssefsolh.personalwallet.presentation.home

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Tells on Home what the monthly check of the data has found. */
class DataCheckNotice @Inject constructor(private val record: CheckRecord) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = record.result.map { result ->
        when {
            result == null || result.isClosed -> null
            result.isFileDamaged -> HomeNotice(
                importance = HomeNotice.Importance.DATA_AT_RISK,
                title = uiText(R.string.notice_file_damaged_title),
                text = uiText(R.string.notice_file_damaged_text),
                actionLabel = uiText(R.string.backup_now),
                destination = BackupRoute
            )
            result.hasWrongBalances -> HomeNotice(
                importance = HomeNotice.Importance.DATA_AT_RISK,
                title = uiText(R.string.notice_balances_title),
                text = uiText(R.string.notice_balances_text),
                actionLabel = uiText(R.string.notice_balances_action),
                destination = BalanceCheckRoute
            )
            else -> null
        }
    }

    override suspend fun onDismissed() = record.update { it.copy(isClosed = true) }
}
