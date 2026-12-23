package com.youssefsolh.personalwallet.presentation.viewmodel

import android.annotation.SuppressLint
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** On Robolectric for its Bundle, which is what Android keeps while an app is closed. */
@RunWith(RobolectricTestRunner::class)
class FormMemoryTest {

    /** The handle a view model gets after Android closed the app and the user came back. */
    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle =
        SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    @Test
    fun `what was typed last comes back`() {
        val before = SavedStateHandle()
        var amount = "1"
        before.keepForm { mapOf("amount" to amount, "category" to null) }
        amount = "12.50"

        assertThat(before.afterProcessDeath().keptForm()).containsExactly("amount", "12.50", "category", null)
    }

    @Test
    fun `a new form has nothing to bring back`() {
        assertThat(SavedStateHandle().keptForm()).isNull()
        val saved = SavedStateHandle().apply { keepForm { null } }
        assertThat(saved.afterProcessDeath().keptForm()).isNull()
    }
}
