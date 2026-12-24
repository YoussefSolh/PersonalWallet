package com.youssefsolh.personalwallet.presentation.help

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** After a crash, Home asks once whether to send a report. The report stays under Help for a while. */
class CrashNotice @Inject constructor(private val notes: CrashNotes, private val exits: LastExits) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = notes.hasNew
        .onStart { resultOf { exits.look() } }
        .flowOn(Dispatchers.IO)
        .map { hasNew -> if (hasNew) NOTICE else null }

    override suspend fun onDismissed() = withContext(Dispatchers.IO) { notes.markSeen() }

    private companion object {
        val NOTICE = HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = uiText(R.string.crash_title),
            text = uiText(R.string.crash_notice_text),
            actionLabel = uiText(R.string.crash_notice_action),
            destination = CrashReportRoute
        )
    }
}
