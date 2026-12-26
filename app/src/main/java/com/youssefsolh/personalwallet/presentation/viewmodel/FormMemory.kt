package com.youssefsolh.personalwallet.presentation.viewmodel

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private const val FORM = "form"
private const val AT_FIRST = "form_at_first"

/**
 * What the user has filled into a form, so that it is not lost without a word:
 *
 * - After Android has closed the app in the background, [kept] has it, to put it back.
 * - Before the user leaves the form, the screen asks, but only while there are [hasChanges].
 *
 * Both go by the fields of the form as texts, which [fieldsOf] reads from its state. It returns
 * null while there is no form to fill in: before it is loaded, and once it is saved. A new field
 * only has to be added there, and where [kept] is put back.
 */
internal class FormMemory<S>(
    private val savedState: SavedStateHandle,
    private val state: StateFlow<S>,
    /** Fields that only say how the others came about. They are kept, but are no change by themselves. */
    private val notes: Set<String> = emptySet(),
    private val fieldsOf: (S) -> Map<String, String?>?
) {
    /** All that was on the form when Android closed the app. Null in a form that was opened just now. */
    val last: Map<String, String?>? = savedState.keptForm()
    private val lastAtFirst: Map<String, String?> = savedState.readTexts(AT_FIRST).orEmpty()

    /** What the fields hold as long as the user changes nothing. Null until the app has filled them in. */
    private val atFirst = MutableStateFlow<Map<String, String?>?>(null)

    init {
        // While the form is still being loaded, what came back with the app has not been put into it yet
        savedState.keepTexts(FORM) { fieldsOf(state.value) ?: last.takeIf { atFirst.value == null } }
        savedState.keepTexts(AT_FIRST) { atFirst.value ?: lastAtFirst }
    }

    /** Null while there is no form yet. */
    private val differs: Flow<Boolean?> = combine(state, atFirst) { now, first ->
        val fields = fieldsOf(now)
        if (fields == null || first == null) null else fields.any { (name, value) -> name !in notes && first[name] != value }
    }

    /** Whether something would be lost if the form was closed now. */
    val hasChanges: Flow<Boolean> = differs.map { it == true }.distinctUntilChanged()

    /** Whether the form is there and nothing would be lost. Until it is loaded, there may be something from the last time. */
    val isUntouched: Flow<Boolean> = differs.map { it == false }.distinctUntilChanged()

    /** Runs [change], in which the app fills in the form by itself. That is not a change by the user. */
    fun filledIn(change: () -> Unit) {
        val before = fieldsOf(state.value)
        change()
        val after = fieldsOf(state.value) ?: return
        atFirst.update { first ->
            if (first == null || before == null) after else first + after.filter { (name, value) -> before[name] != value }
        }
    }

    /** Whether the user had changed the field [name] when Android closed the app. */
    fun hadChanged(name: String): Boolean = last != null && last[name] != lastAtFirst[name]

    /**
     * What to put back into the form after Android had closed the app, or null when there is
     * nothing. These are the fields as the app has filled them in now, with the ones that the user
     * had changed: whatever has changed elsewhere in the meantime is not taken back.
     */
    fun kept(): Map<String, String?>? {
        if (last == null) return null
        val now = fieldsOf(state.value)
        if (now == null) {
            // The app has not filled in anything, so all of it comes from the last time
            atFirst.value = lastAtFirst
            return last
        }
        val changed = last.filter { (name, value) -> name in notes || name !in lastAtFirst || lastAtFirst[name] != value }
        // What the app looks up later, such as the default currency, it leaves out where the user has chosen something else
        val notYetFilledIn = lastAtFirst.filterKeys { it in changed && now[it] == null }
        atFirst.update { it?.plus(notYetFilledIn) }
        return now + changed
    }
}

/**
 * Keeps texts such as the filters of a list when Android closes the app in the background. [form]
 * is asked for them at that moment, and returns null when there is nothing worth keeping. A form
 * that is saved has a [FormMemory].
 */
internal fun SavedStateHandle.keepForm(form: () -> Map<String, String?>?) = keepTexts(FORM, form)

/** What [keepForm] saved before the app was closed; null on a screen that was opened just now. */
internal fun SavedStateHandle.keptForm(): Map<String, String?>? = readTexts(FORM)

private fun SavedStateHandle.keepTexts(key: String, texts: () -> Map<String, String?>?) = setSavedStateProvider(key) {
    Bundle().apply { texts()?.forEach { (name, value) -> putString(name, value) } }
}

private fun SavedStateHandle.readTexts(key: String): Map<String, String?>? {
    val saved = get<Bundle>(key)?.takeIf { !it.isEmpty } ?: return null
    return saved.keySet().associateWith { saved.getString(it) }
}
