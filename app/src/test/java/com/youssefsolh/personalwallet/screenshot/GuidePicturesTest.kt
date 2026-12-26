package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.guide.GuideAction
import com.youssefsolh.personalwallet.presentation.guide.GuideBubble
import com.youssefsolh.personalwallet.presentation.guide.GuideBubbleActions
import com.youssefsolh.personalwallet.presentation.guide.GuideOverlay
import com.youssefsolh.personalwallet.presentation.guide.GuideSheet
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.GuideTargets
import com.youssefsolh.personalwallet.presentation.guide.GuideTip
import com.youssefsolh.personalwallet.presentation.guide.GuideTipContent
import com.youssefsolh.personalwallet.presentation.guide.LocalGuideTargets
import com.youssefsolh.personalwallet.presentation.guide.ManualChapter
import com.youssefsolh.personalwallet.presentation.guide.ManualChapterContent
import com.youssefsolh.personalwallet.presentation.guide.ManualContent
import com.youssefsolh.personalwallet.presentation.guide.MiniPagePicture
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.help.ReportAndContactButtons
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.HomeUiState
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The tour over the real pages, the question after the first start, and the manual. */
class GuidePicturesTest : ScreenPictures() {

    @Composable
    private fun Tour(target: GuideTarget, action: GuideAction, text: String, step: Int, page: @Composable () -> Unit) {
        val targets = remember { GuideTargets() }
        CompositionLocalProvider(LocalGuideTargets provides targets) {
            Box {
                page()
                val view = LocalView.current
                // Without a real display nothing is laid out again when it has only been scrolled
                LaunchedEffect(Unit) {
                    repeat(30) { withFrameNanos { view.requestLayout() } }
                }
                LaunchedEffect(Unit) {
                    targets.want(target)
                    // The page is only there after the first layout
                    while (!targets.find(target, inList = true)) withFrameNanos { }
                    targets.bringIntoView(target)
                }
                GuideOverlay(
                    bubble = GuideBubble(text = text, step = stringResource(R.string.guide_step, step, 5), action = action),
                    target = targets.bounds,
                    actions = GuideBubbleActions()
                )
            }
        }
    }

    @Composable
    private fun Home(state: HomeUiState) = TabScreen(TopLevelTab.HOME) { HomeContent(state, HomeActions(), TransactionActions()) }

    @Composable
    private fun Purse() = Tour(GuideTarget.FIRST_BALANCE, GuideAction.OPEN, stringResource(R.string.guide_purse), step = 1) {
        Home(HomeSamples.homeNew)
    }

    @Test
    fun purse() = capture("guide_purse") { Purse() }

    @Test
    fun purseInArabic() = captureArabic("guide_purse") { Purse() }

    @Test
    fun purseWithLargeText() = captureLargeText("guide_purse") { Purse() }

    @Test
    fun purseSideways() {
        RuntimeEnvironment.setQualifiers("w740dp-h360dp-land")
        draw("guide_purse_sideways", ThemeMode.LIGHT) { Purse() }
    }

    @Composable
    private fun Category() = Tour(GuideTarget.CATEGORY, GuideAction.CHOOSE, stringResource(R.string.guide_expense_category), step = 3) {
        AddTransactionContent(
            EntrySampleData.typing.copy(description = "", matches = emptyList()),
            AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {}
        )
    }

    @Test
    fun category() = capture("guide_category") { Category() }

    /** What the keyboard leaves of a small phone. */
    @Test
    fun categoryAboveTheKeyboard() {
        RuntimeEnvironment.setQualifiers("w360dp-h400dp")
        draw("guide_category_keyboard", ThemeMode.LIGHT) { Category() }
    }

    @Test
    fun total() = capture("guide_total") {
        Tour(GuideTarget.TOTAL, GuideAction.LOOK, stringResource(R.string.guide_total), step = 4) { Home(HomeSamples.home) }
    }

    @Composable
    private fun Offer() = Box {
        Home(HomeSamples.homeNew)
        GuideSheet(
            title = stringResource(R.string.guide_offer_title),
            text = stringResource(R.string.guide_offer_text),
            yes = R.string.guide_offer_yes,
            onYes = {},
            no = R.string.guide_offer_later,
            onNo = {},
            isQuestion = true
        )
    }

    @Test
    fun offer() = capture("guide_offer") { Offer() }

    @Test
    fun offerInArabic() = captureArabic("guide_offer") { Offer() }

    @Test
    fun offerWithLargeText() = captureLargeText("guide_offer") { Offer() }

    @Test
    @Config(qualifiers = "+h400dp")
    fun tips() = capture("guide_tips") {
        Column { GuideTip.entries.forEach { GuideTipContent(it, onClose = {}, Modifier.padding(16.dp)) } }
    }

    /** Every way to get help is offered, though a build without addresses leaves two of them out. */
    @Composable
    private fun Manual(query: String = "", open: Set<HelpTopic> = emptySet()) = ManualContent(
        query = query,
        onQueryChanged = {},
        open = open,
        onToggle = {},
        onOpenChapter = {},
        onNavigateBack = {},
        more = {
            ReportAndContactButtons(
                modifier = Modifier.padding(16.dp),
                title = stringResource(R.string.help_more_title),
                onOpenReport = {},
                onContact = {},
                onOpenWebsite = {}
            )
        }
    )

    @Test
    @Config(qualifiers = "+h1100dp")
    fun manual() = capture("manual") { Manual() }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun manualInArabic() = captureArabic("manual") { Manual() }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun manualWithLargeText() = captureLargeText("manual") { Manual() }

    @Test
    fun manualSearch() = capture("manual_search") { Manual(query = "password", open = setOf(HelpTopic.BACKUP_PASSWORD)) }

    @Test
    fun manualNothingFound() = capture("manual_nothing") { Manual(query = "zebra") }

    @Composable
    private fun Chapter(chapter: ManualChapter) = ManualChapterContent(
        chapter = chapter, open = setOf(HelpTopic.DEBIT_CARD, HelpTopic.WORTH), onToggle = {}, onShowTour = {}, onNavigateBack = {}
    )

    @Test
    @Config(qualifiers = "+h1300dp")
    fun chapter() = capture("manual_chapter") { Chapter(ManualChapter.WALLETS) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun chapterInArabic() = captureArabic("manual_chapter") { Chapter(ManualChapter.WALLETS) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun chapterWithLargeText() = captureLargeText("manual_chapter") { Chapter(ManualChapter.BACKUP) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun chapterAboutGroups() = capture("manual_chapter_groups") { Chapter(ManualChapter.GROUPS) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun chapterAboutGroupsInArabic() = captureArabic("manual_chapter_groups") { Chapter(ManualChapter.GROUPS) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun chapterAboutPlanning() = capture("manual_chapter_planning") { Chapter(ManualChapter.PLANNING) }

    /** The small drawings side by side. */
    @Test
    @Config(qualifiers = "+w900dp-h750dp")
    fun drawings() = capture("manual_drawings") {
        Column {
            ManualChapter.entries.chunked(5).forEach { row ->
                Row { row.forEach { MiniPagePicture(it.picture, Modifier.padding(4.dp)) } }
            }
        }
    }
}
