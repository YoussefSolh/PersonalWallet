package com.youssefsolh.personalwallet.presentation.help

import androidx.annotation.ArrayRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.util.Locale
import javax.inject.Inject

/**
 * What changed in each version, the newest first. A version that changes something people notice
 * gets an entry on top, with its points in strings_help.xml in every language. After the update
 * to it, Home points here once. A version that only mends something needs no entry.
 */
enum class WhatsNew(
    val version: String,
    @ArrayRes val points: Int,
    /** More points, behind the others, each only where its feature is offered. */
    val pointsOfFeatures: Map<Feature, Int> = emptyMap()
) {
    V0_8_0(
        "0.8.0", R.array.whats_new_0_8_0,
        mapOf(Feature.QUESTIONS to R.string.whats_new_ask, Feature.RECEIPTS to R.string.whats_new_receipt)
    ),
    V0_7_0("0.7.0", R.array.whats_new_0_7_0),
    V0_6_0("0.6.0", R.array.whats_new_0_6_0),
    V0_5_0("0.5.0", R.array.whats_new_0_5_0),
    V0_4_0("0.4.0", R.array.whats_new_0_4_0),
    V0_3_0("0.3.0", R.array.whats_new_0_3_0),
    V0_1_0("0.1.0", R.array.whats_new_0_1_0);

    /** The points in [pointsOfFeatures] for a phone in [language]. */
    fun morePointsIn(language: String, isOffered: Feature.(String) -> Boolean = Feature::isOffered): List<Int> =
        pointsOfFeatures.filterKeys { it.isOffered(language) }.values.toList()

    companion object {
        val newest: WhatsNew get() = entries.first()

        /** The entries for a phone in [language]. What a version did not offer in it is no news there: Russian sentences came later. */
        fun shownIn(language: String): List<WhatsNew> = entries.filter { it != V0_5_0 || Feature.SENTENCES.isOffered(language) && language != "ru" }
    }
}

/** How the app got onto this phone. */
fun interface Installation {
    /** False as soon as the app has been updated. */
    fun isFirst(): Boolean
}

/** Remembers which entry of [WhatsNew] was the newest when the user last knew all of them. */
class WhatsNewMemory @Inject constructor(
    private val settings: DataStore<Preferences>,
    private val installation: Installation
) {
    /**
     * Whether an entry that is shown in the language of the phone came after the one the user knew last. On a new phone
     * everything is new, so there is nothing to point out.
     */
    val hasNews: Flow<Boolean> = settings.data
        .onStart { if (installation.isFirst()) settings.edit { if (it[KNOWN] == null) it[KNOWN] = WhatsNew.newest.version } }
        .map { stored ->
            val known = WhatsNew.entries.find { it.version == stored[KNOWN] }
            val newestHere = WhatsNew.shownIn(Locale.getDefault().language).first()
            known == null || newestHere < known
        }
        .distinctUntilChanged()

    suspend fun markSeen() {
        settings.edit { it[KNOWN] = WhatsNew.newest.version }
    }

    private companion object {
        val KNOWN = stringPreferencesKey("whats_new_known")
    }
}

class WhatsNewNotice @Inject constructor(private val memory: WhatsNewMemory) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = memory.hasNews.map { hasNews -> if (hasNews) NOTICE else null }

    override suspend fun onDismissed() = memory.markSeen()

    private companion object {
        val NOTICE = HomeNotice(
            importance = HomeNotice.Importance.HINT,
            title = uiText(R.string.whats_new_notice_title),
            text = uiText(R.string.whats_new_notice_text),
            actionLabel = uiText(R.string.whats_new_notice_action),
            destination = WhatsNewRoute
        )
    }
}
