package com.youssefsolh.personalwallet.presentation.home

import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import kotlinx.coroutines.flow.Flow

/** Something Home tells the user when it matters: no copy for a month, a bill that is due. */
data class HomeNotice(
    val importance: Importance,
    val title: UiText,
    val text: UiText,
    val actionLabel: UiText,
    /** The route the action opens, see Routes.kt. */
    val destination: Any
) {
    /** Home shows one notice at a time, the first of these first. */
    enum class Importance { DATA_AT_RISK, DUE, HINT }
}

/**
 * A part of the app that may have something to tell on Home. Provided into the set of all
 * sources with `@Binds @IntoSet`, so that Home does not have to know the parts.
 */
interface HomeNoticeSource {
    /** The notice of the moment, or null when there is nothing to tell. */
    fun observe(): Flow<HomeNotice?>

    /** The user closed the notice. It should stay away until there is a new reason for it. */
    suspend fun onDismissed()
}
