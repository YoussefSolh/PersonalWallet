package com.youssefsolh.personalwallet.presentation.shortfall

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.shortfall.ShortfallAlerts
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.presentation.alerts.AlertNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject

/** Money that will run short, on Home. What is doubtful is only behind the bell. */
class ShortfallNotice @Inject constructor(source: ShortfallAlerts, store: AlertStore) : AlertNotice(source, store) {
    override fun noticeOf(alert: Alert): HomeNotice? = (alert.subject as? Alert.Subject.RunsShort)?.shortfall?.takeUnless { it.isDoubtful }?.let {
        HomeNotice(
            importance = HomeNotice.Importance.DUE,
            title = shortfallTitle(it),
            text = shortfallLines(it).first(),
            actionLabel = uiText(R.string.notice_bills_action),
            destination = ShortfallsRoute
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ShortfallModule {
    @Binds
    @IntoSet
    abstract fun shortfallAlerts(impl: ShortfallAlerts): AlertSource

    @Binds
    @IntoSet
    abstract fun shortfallNotice(impl: ShortfallNotice): HomeNoticeSource
}
