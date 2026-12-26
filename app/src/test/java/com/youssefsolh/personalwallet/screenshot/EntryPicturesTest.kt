package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import java.util.Locale
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The form of a transaction in its different states, the page with all categories, and the list of categories. */
class EntryPicturesTest : ScreenPictures() {

    @Composable
    private fun Form(state: AddTransactionUiState) =
        AddTransactionContent(state = state, actions = AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})

    @Composable
    private fun Categories() = CategoryPage(
        categories = EntrySampleData.expense,
        selectedId = "expense_transport",
        use = EntrySampleData.categoryUse,
        onSelected = {},
        onAddCategory = {},
        onClose = {}
    )

    @Composable
    private fun CategoryList() = CategoryListContent(
        state = EntrySampleData.categoryList,
        onNavigateBack = {},
        onAdd = {},
        onEdit = {},
        onDelete = {},
        onRetry = {},
        onMessageShown = {}
    )

    @Test
    fun empty() = capture("entry_empty") { Form(EntrySampleData.empty) }

    @Test
    fun suggestions() = capture("entry_suggestions") { Form(EntrySampleData.withSuggestions) }

    @Test
    fun suggestionsInArabic() = captureArabic("entry_suggestions") { Form(EntrySampleData.withSuggestions) }

    /** Tall enough to show how far the form goes. */
    @Test
    @Config(qualifiers = "+h1300dp")
    fun suggestionsWithLargeText() = captureLargeText("entry_suggestions") { Form(EntrySampleData.withSuggestions) }

    /** While it is being written, after it has filled in the form, and when it was about something else. */
    @Test
    fun sentence() = capture("entry_sentence") { Form(EntrySampleData.sentence) }

    @Test
    fun sentenceInArabic() = captureArabic("entry_sentence") { Form(EntrySampleData.sentence.copy(sentence = "قهوة ٣٥ أمس كاش")) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun sentenceWithLargeText() = captureLargeText("entry_sentence") { Form(EntrySampleData.sentence) }

    @Test
    fun sentenceUnderstood() = capture("entry_sentence_understood") { Form(EntrySampleData.understood) }

    @Test
    fun sentenceUnderstoodInArabic() = captureArabic("entry_sentence_understood") { Form(EntrySampleData.understood) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun sentenceUnderstoodWithLargeText() = captureLargeText("entry_sentence_understood") { Form(EntrySampleData.understood) }

    @Test
    fun sentenceUnderstoodInPart() = capture("entry_sentence_in_part") { Form(EntrySampleData.understoodInPart) }

    @Test
    fun sentenceAboutATransfer() = capture("entry_sentence_transfer") { Form(EntrySampleData.sentenceAboutTransfer) }

    private fun captureRussian(name: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+ru")
        Locale.setDefault(Locale.forLanguageTag("ru"))
        capture("${name}_ru", content)
    }

    @Test
    fun sentenceInRussian() = captureRussian("entry_sentence") { Form(EntrySampleData.russianSentence) }

    @Test
    fun sentenceOfferedInRussian() = captureRussian("entry_suggestions") { Form(EntrySampleData.withSuggestions) }

    @Test
    fun sentenceUnderstoodInRussian() = captureRussian("entry_sentence_understood") { Form(EntrySampleData.russianUnderstood) }

    @Test
    fun sentenceWithAnUnclearCurrency() = captureRussian("entry_sentence_currency") { Form(EntrySampleData.unclearCurrency) }

    @Test
    fun typing() = capture("entry_typing") { Form(EntrySampleData.typing) }

    @Test
    fun typingInArabic() = captureArabic("entry_typing") { Form(EntrySampleData.typing) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun typingWithLargeText() = captureLargeText("entry_typing") { Form(EntrySampleData.typing) }

    /** What a small phone, 640dp high, has left above its keyboard. */
    @Test
    @Config(qualifiers = "+h340dp")
    fun aboveTheKeyboardOfASmallPhone() = capture("entry_small_phone") { Form(EntrySampleData.typing.copy(description = "", matches = emptyList())) }

    @Test
    fun transfer() = capture("entry_transfer") { Form(EntrySampleData.transfer) }

    @Test
    fun transferInArabic() = captureArabic("entry_transfer") { Form(EntrySampleData.transfer) }

    @Test
    fun transferWithLargeText() = captureLargeText("entry_transfer") { Form(EntrySampleData.transfer) }

    @Test
    fun transferBetweenCurrencies() = capture("entry_transfer_currencies") { Form(EntrySampleData.transferBetweenCurrencies) }

    @Test
    fun transferBetweenCurrenciesInArabic() = captureArabic("entry_transfer_currencies") { Form(EntrySampleData.transferBetweenCurrencies) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun editedTransfer() = capture("entry_transfer_edited") { Form(EntrySampleData.editedTransfer) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun editedTransferInArabic() = captureArabic("entry_transfer_edited") { Form(EntrySampleData.editedTransfer) }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun editedTransferWithLargeText() = captureLargeText("entry_transfer_edited") { Form(EntrySampleData.editedTransfer) }

    @Test
    fun transferWithOneWallet() = capture("entry_transfer_one_wallet") {
        Form(EntrySampleData.transfer.copy(allWallets = SampleData.wallets.filter { it.id == "w1" }, destinationWalletId = null))
    }

    @Test
    fun editing() = capture("entry_editing") { Form(EntrySampleData.editing) }

    @Test
    fun categoryPage() = capture("category_page") { Categories() }

    @Test
    fun categoryPageInArabic() = captureArabic("category_page") { Categories() }

    @Test
    fun categoryPageWithLargeText() = captureLargeText("category_page") { Categories() }

    @Test
    fun categoryList() = capture("category_list") { CategoryList() }

    @Test
    fun categoryListInArabic() = captureArabic("category_list") { CategoryList() }

    @Test
    fun categoryListWithLargeText() = captureLargeText("category_list") { CategoryList() }

    @Test
    fun subcategory() = capture("category_subcategory") {
        AddCategoryContent(state = EntrySampleData.subcategory, actions = AddCategoryActions(), onNavigateBack = {})
    }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun split() = capture("entry_split") { Form(SplitSamples.form) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun splitInArabic() = captureArabic("entry_split") { Form(SplitSamples.form) }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun splitWithLargeText() = captureLargeText("entry_split") { Form(SplitSamples.form) }

    /** After trying to save it. */
    @Test
    @Config(qualifiers = "+h1000dp")
    fun splitWithSomethingLeft() = capture("entry_split_open") { Form(SplitSamples.withProblems) }
}
