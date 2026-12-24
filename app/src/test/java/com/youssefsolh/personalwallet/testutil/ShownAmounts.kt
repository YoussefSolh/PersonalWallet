package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import org.junit.rules.ExternalResource

/** For tests that hide the amounts: afterwards they are shown again, for all other tests. */
class ShownAmounts : ExternalResource() {
    override fun after() {
        areAmountsHidden = false
    }
}
