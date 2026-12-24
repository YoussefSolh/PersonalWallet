package com.youssefsolh.personalwallet.testutil

import android.os.Looper
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * For tests that hide the amounts: afterwards they are shown again, for all other tests. With a rule
 * for Compose this one has to be the outer one, so that nothing is on the screen any more.
 */
class ShownAmounts : ExternalResource() {
    override fun after() {
        areAmountsHidden = false
        // Compose tells the main thread about the change, once. Robolectric forgets what that has not
        // done by the end of a test, and then no later test in this process would hear of any change
        Looper.getMainLooper()?.let { shadowOf(it).idle() }
    }
}
