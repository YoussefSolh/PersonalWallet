package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class OnlyDepositsTest {
    private fun linesOf(text: String): List<String> =
        OpenedFile.open(text.toByteArray(), null, emptyList(), ImportSamples.NOW, ImportSamples.utc, Locale.UK).let { ImportSamples.lines(it.read(it.findReading())) }

    @Test
    fun `OFX deposits`() {
        assertThat(
            linesOf("OFXHEADER:100\n\n<OFX><STMTRS><CURDEF>EUR<STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20260404<TRNAMT>1800.00<NAME>Salary</STMTTRN></STMTRS></OFX>")
        ).containsExactly("2026-04-04 INCOME 1800.00 EUR | Salary")
    }

    @Test
    fun `QIF deposits`() {
        assertThat(linesOf("!Type:Bank\nD25/03/2026\nT1800.00\nPSalary\n^\n").single()).contains("INCOME")
    }
}
