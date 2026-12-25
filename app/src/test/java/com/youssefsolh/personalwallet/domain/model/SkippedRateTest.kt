package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class SkippedRateTest {

    @Test
    fun `it comes back from the settings as it was`() {
        for (rate in listOf("89500", "8.95E+4", "0.0000103452", "1E-30")) {
            val skipped = SkippedRate("LBP", "USD", BigDecimal(rate))
            assertThat(SkippedRate.fromText(skipped.toText())).isEqualTo(skipped)
        }
    }

    @Test
    fun `an entry that makes no sense is left out`() {
        for (text in listOf("", "LBP", "LBP USD", "LBP USD much", "LBP USD 1E+999999999")) {
            assertThat(SkippedRate.fromText(text)).isNull()
        }
    }
}
