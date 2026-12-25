package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionSums
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.FilterSheetContent
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.tags.ChooseTagsDialog
import com.youssefsolh.personalwallet.presentation.tags.EntryTagsRow
import com.youssefsolh.personalwallet.presentation.tags.LocalOpenTag
import com.youssefsolh.personalwallet.presentation.tags.RenameTagDialog
import com.youssefsolh.personalwallet.presentation.tags.TagsActions
import com.youssefsolh.personalwallet.presentation.tags.TagsContent
import com.youssefsolh.personalwallet.presentation.tags.TagsUiState
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import org.junit.Test
import java.math.BigDecimal

/** Tags: their page in Settings, and where transactions show them. */
class TagPicturesTest : ScreenPictures() {

    private val known = listOf(
        UsedTag("Holiday 2027", 24), UsedTag("Wedding of Kim and Sam", 7), UsedTag("Work", 112), UsedTag("Café", 1), UsedTag("رحلة العمرة", 5)
    )
    private val several = listOf("Holiday 2027", "Work", "Wedding of Kim and Sam")

    @Composable
    private fun Page(tags: List<UsedTag> = known) = TagsContent(TagsUiState(tags = tags, isLoading = false), TagsActions())

    @Test
    fun page() = capture("tags") { Page() }

    @Test
    fun pageInArabic() = captureArabic("tags") { Page() }

    @Test
    fun pageInLargeText() = captureLargeText("tags") { Page() }

    @Test
    fun empty() = capture("tags_empty") { Page(emptyList()) }

    @Test
    fun rename() = capture("tag_rename") {
        RenameTagDialog(tag = "Work", tags = known, onRename = {}, onDismiss = {})
    }

    @Composable
    private fun Chooser(tags: List<String>) = ChooseTagsDialog(tags = tags, known = known, onChosen = {}, onDismiss = {})

    @Test
    fun chooser() = capture("tags_choose") { Chooser(several.take(1)) }

    @Test
    fun chooserInArabic() = captureArabic("tags_choose") { Chooser(several.take(1)) }

    @Test
    fun chooserInLargeText() = captureLargeText("tags_choose") { Chooser(several.take(1)) }

    @Test
    fun form() = capture("entry_tags") {
        AddTransactionContent(
            state = EntrySampleData.editing,
            actions = AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {},
            tags = { EntryTagsRow(several.take(2), onRemove = {}, onAdd = {}, Modifier.padding(horizontal = 16.dp)) }
        )
    }

    private fun tagged(id: String, tags: List<String>): ListedTransaction = HomeSamples.listed(id).let { row ->
        row.copy(item = row.item.copy(transaction = row.item.transaction.copy(tags = tags)))
    }

    @Composable
    private fun Details() = CompositionLocalProvider(LocalOpenTag provides {}) {
        TransactionDetailsContent(row = tagged("shop", several), onEdit = {}, onRepeat = {}, onDelete = {}, onOpenDebts = {})
    }

    @Test
    fun details() = capture("transaction_details_tags") { Details() }

    @Test
    fun detailsInArabic() = captureArabic("transaction_details_tags") { Details() }

    /** The page of a tag. Next to a category and a wallet there is no room for it, elsewhere the line names it. */
    private val list = HomeSamples.pickedDays.let { state ->
        state.copy(
            filters = ListFilters(tag = "Holiday 2027"),
            tags = known,
            sums = TransactionSums(
                count = 24, moneyIn = BigDecimal("120.00"), moneyOut = BigDecimal("1893.35"), moved = BigDecimal("600.00"), unit = SampleData.usd.unit
            ),
            days = state.days.map { day -> day.copy(rows = day.rows.map { tagged(it.id, several.take(1)) }) }
        )
    }

    @Composable
    private fun List() = TransactionsContent(list, SearchActions(), TransactionActions(), onAdd = null, onNavigateBack = {})

    @Test
    fun pageOfATag() = capture("transactions_tag") { List() }

    @Test
    fun pageOfATagInArabic() = captureArabic("transactions_tag") { List() }

    @Test
    fun filter() = capture("transactions_filter_tag") {
        Column { FilterSheetContent(state = list, onFiltersChanged = {}, onDone = {}, offersWallets = true) }
    }
}
