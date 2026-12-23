package com.youssefsolh.personalwallet.presentation.viewmodel

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle

private const val FORM = "form"

/**
 * Keeps what was typed into a form when Android closes the app in the background, for
 * example while the user looks something up elsewhere. [form] is asked for the values at
 * that moment, and returns null when there is nothing worth keeping.
 */
internal fun SavedStateHandle.keepForm(form: () -> Map<String, String?>?) = setSavedStateProvider(FORM) {
    Bundle().apply { form()?.forEach { (name, value) -> putString(name, value) } }
}

/** What [keepForm] saved before the app was closed; null in a form that was opened just now. */
internal fun SavedStateHandle.keptForm(): Map<String, String?>? {
    val saved = get<Bundle>(FORM)?.takeIf { !it.isEmpty } ?: return null
    return saved.keySet().associateWith { saved.getString(it) }
}
