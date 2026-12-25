package com.youssefsolh.personalwallet.presentation.guide

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** A short word on a page, once, for someone who is new to the app. */
enum class GuideTip { REPORTS, PLANNING, BACKUP }

/**
 * What of the guide is still to be offered. Nothing is, until the app has been set up: whoever updates
 * from an earlier version knows the app and reads about the guide in "What's new".
 */
@Singleton
class GuideMemory @Inject constructor(private val settings: DataStore<Preferences>) {

    /** Whether the tour has still to be offered. The question is asked once. */
    val isOfferOpen: Flow<Boolean> = settings.data.map { it[OFFER_OPEN] ?: false }.distinctUntilChanged()

    /** The tips that were not read yet. */
    val openTips: Flow<Set<GuideTip>> = settings.data
        .map { stored -> stored[OPEN_TIPS].orEmpty().mapNotNull { name -> GuideTip.entries.find { it.name == name } }.toSet() }
        .distinctUntilChanged()

    /** The app has just been set up, new or with a backup. */
    suspend fun onSetUp() {
        settings.edit {
            it[OFFER_OPEN] = true
            it[OPEN_TIPS] = GuideTip.entries.map { tip -> tip.name }.toSet()
        }
    }

    suspend fun onOfferAnswered() {
        settings.edit { it.remove(OFFER_OPEN) }
    }

    suspend fun onTipRead(tip: GuideTip) {
        settings.edit { it[OPEN_TIPS] = it[OPEN_TIPS].orEmpty() - tip.name }
    }

    private companion object {
        val OFFER_OPEN = booleanPreferencesKey("guide_offer_open")
        val OPEN_TIPS = stringSetPreferencesKey("guide_open_tips")
    }
}
