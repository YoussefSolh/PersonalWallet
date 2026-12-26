package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.importing.message
import com.youssefsolh.personalwallet.presentation.matching.MatchActions
import com.youssefsolh.personalwallet.presentation.matching.MatchContent
import com.youssefsolh.personalwallet.presentation.matching.MatchUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** A wallet next to a file of the bank. A long page is drawn on a tall screen. */
class MatchPicturesTest : ScreenPictures() {

    @Composable
    private fun Match(state: MatchUiState) = MatchContent(state, MatchActions(), TransactionActions())

    @Test
    fun start() = capture("match_start") { Match(MatchSamples.start) }

    @Test
    fun `start in Arabic with a file that is none`() =
        captureArabic("match_start") { Match(MatchSamples.start.copy(failure = ImportFailure.PDF.message())) }

    @Test
    fun accounts() = capture("match_accounts") { Match(MatchSamples.accounts) }

    @Test
    @Config(qualifiers = "+h2700dp")
    fun result() = capture("match_result") { Match(MatchSamples.result) }

    @Test
    @Config(qualifiers = "+h2700dp")
    fun `result in Arabic`() = captureArabic("match_result") { Match(MatchSamples.result) }

    @Test
    @Config(qualifiers = "+h4600dp")
    fun `result in large text`() = captureLargeText("match_result") { Match(MatchSamples.result) }

    @Test
    @Config(qualifiers = "+w1000dp-h1200dp")
    fun `result on a tablet`() = capture("match_tablet") { Match(MatchSamples.result) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun `planned payments`() = capture("match_planned") { Match(MatchSamples.planned) }

    @Test
    @Config(qualifiers = "+h1900dp")
    fun `planned payments in Arabic`() = captureArabic("match_planned") { Match(MatchSamples.planned) }

    @Test
    @Config(qualifiers = "+h3000dp")
    fun `planned payments in large text`() = captureLargeText("match_planned") { Match(MatchSamples.planned) }

    @Test
    fun `everything found`() = capture("match_all_found") { Match(MatchSamples.allFound) }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun `a difference that is explained`() = capture("match_explained") { Match(MatchSamples.explained) }
}
