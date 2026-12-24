package com.youssefsolh.personalwallet.presentation.planning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpcomingEntry
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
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

/** Tells on Home that bills are due and wait for an answer. */
class BillNotice @Inject constructor(
    private val getUpcoming: GetUpcomingUseCase,
    private val settings: DataStore<Preferences>,
    private val dailyWork: DailyWorkStore
) : HomeNoticeSource {

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private fun waiting(): Flow<List<UpcomingEntry>> =
        getUpcoming.observe(days = 0, now = now).map { entries -> entries.filter { it.isWaiting } }

    override fun observe(): Flow<HomeNotice?> =
        combine(waiting(), settings.data.map { it[CLOSED].orEmpty() }.distinctUntilChanged(), dailyWork.times) { bills, closed, work ->
            when {
                // It comes back with the next bill, and then speaks of all that are due
                bills.all { it.key in closed } -> null
                work.isLongAgo(now()) && bills.any { !it.rule.asksFirst } -> backlogNotice
                else -> notice(bills)
            }
        }

    /** One question for all of them waits in the list. */
    private val backlogNotice = HomeNotice(
        importance = HomeNotice.Importance.DUE,
        title = uiText(R.string.notice_backlog_title),
        text = uiText(R.string.notice_backlog_text),
        actionLabel = uiText(R.string.notice_bills_action),
        destination = RecurringRoute
    )

    private fun notice(bills: List<UpcomingEntry>): HomeNotice {
        val oldest = bills.first()
        val single = bills.size == 1
        val daysLeft = LocalDays.number(oldest.date) - LocalDays.number(now())
        return HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = if (single) {
                uiText(R.string.notice_bill_title, ruleName(oldest.rule, oldest.category, oldest.toWallet))
            } else {
                uiText(R.string.notice_bills_title, bills.size)
            },
            text = if (single) dueText(oldest.date, daysLeft.toInt()) else uiText(R.string.notice_bills_text, formatDate(oldest.date)),
            actionLabel = uiText(if (single) R.string.notice_bill_action else R.string.notice_bills_action),
            destination = if (single) BillRoute(oldest.rule.id) else RecurringRoute
        )
    }

    override suspend fun onDismissed() {
        val bills = waiting().first().map { it.key }.toSet()
        settings.edit { it[CLOSED] = bills }
    }

    /** One date of one bill. */
    private val UpcomingEntry.key: String get() = "${rule.id}/${rule.nextIndex}"

    private companion object {
        val CLOSED = stringSetPreferencesKey("bill_notice_closed")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BillNoticeModule {
    @Binds
    @IntoSet
    abstract fun bindBillNotice(impl: BillNotice): HomeNoticeSource
}
