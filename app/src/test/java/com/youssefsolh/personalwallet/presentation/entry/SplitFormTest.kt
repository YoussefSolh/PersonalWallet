package com.youssefsolh.personalwallet.presentation.entry

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MAX_PARTS
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.testutil.LocaleRule
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** The parts on the form by themselves, without a view model. */
class SplitFormTest {

    @get:Rule
    val locale = LocaleRule()

    private val food = category("food")
    private val home = category("home")
    private val gifts = category("gifts")

    private var state = AddTransactionUiState(
        amount = "55", categoryId = "food", categories = listOf(food, home, gifts), sourceWalletId = "w",
        allWallets = listOf(Wallet(id = "w", name = "Cash", balance = BigDecimal.ZERO, currency = "USD", currencySymbol = "$"))
    )
    private val actions = SplitActions(update = { change -> state = change(state) })

    private fun category(id: String) = Category(id = id, name = id, icon = "", color = "", type = TransactionType.EXPENSE)
    private fun amounts() = state.parts.indices.map(state::amountOfPart)
    private fun message() = (state.openAmountText() as? UiText.Resource)?.id
    private fun part(category: String, amount: String, note: String = "") = TransactionPart(category, BigDecimal(amount), note)

    @Test
    fun `the last part takes what the others leave over`() {
        actions.onSplit()
        assertThat(state.parts.map { it.categoryId }).containsExactly("food", null).inOrder()
        assertThat(amounts()).containsExactly("", "55.00").inOrder()

        actions.onAmountChanged(0, "40")
        actions.onCategorySelected(1, home)
        assertThat(amounts()).containsExactly("40", "15.00").inOrder()
        assertThat(message()).isEqualTo(R.string.split_done)
        assertThat(state.checkParts().hasErrors).isFalse()
        assertThat(state.readParts()).containsExactly(part("food", "40.00"), part("home", "15.00")).inOrder()

        // One more: what was left over stays where it is, and the new one starts with nothing
        actions.onAdd()
        assertThat(amounts()).containsExactly("40", "15.00", "").inOrder()
        actions.onAmountChanged(1, "10")
        assertThat(amounts()).containsExactly("40", "10", "5.00").inOrder()
    }

    @Test
    fun `the parts have to make up the whole`() {
        actions.onSplit()
        actions.onAmountChanged(0, "40")
        actions.onCategorySelected(1, home)
        actions.onAmountChanged(1, "10")
        assertThat(message()).isEqualTo(R.string.split_open)
        assertThat(state.openAmount).isEquivalentAccordingToCompareTo(BigDecimal("5"))
        assertThat(state.checkParts().splitError).isNotNull()

        actions.onAmountChanged(1, "15.01")
        assertThat(message()).isEqualTo(R.string.split_too_much)
        assertThat(state.checkParts().hasErrors).isTrue()

        // Another total keeps the rows
        state = state.copy(amount = "55.01")
        assertThat(state.checkParts().hasErrors).isFalse()
    }

    @Test
    fun `too much is said also while the last part follows`() {
        actions.onSplit()
        actions.onAmountChanged(0, "60")
        assertThat(message()).isEqualTo(R.string.split_too_much)
        assertThat(amounts().last()).isEmpty()
        assertThat(state.checkParts().splitError).isNotNull()
    }

    @Test
    fun `a part without a category or an amount says so`() {
        state = state.copy(categoryId = null)
        actions.onSplit()
        actions.onNoteChanged(0, "Bread")
        val checked = state.checkParts()
        assertThat(checked.parts.map { it.categoryError != null }).containsExactly(true, true)
        assertThat(checked.parts.first().amountError).isNotNull()

        state = checked
        actions.onCategorySelected(0, food)
        actions.onAmountChanged(0, "5")
        assertThat(state.parts.first().categoryError).isNull()
        assertThat(state.parts.first().amountError).isNull()
    }

    @Test
    fun `a part that nothing was entered for does not count`() {
        actions.onSplit()
        actions.onAmountChanged(0, "55")
        assertThat(state.checkParts().hasErrors).isFalse()
        assertThat(state.readParts()).containsExactly(part("food", "55.00"))
    }

    @Test
    fun `with one part left it is an ordinary transaction again`() {
        actions.onSplit()
        actions.onCategorySelected(1, home)
        actions.onRemove(0)
        assertThat(state.isSplit).isFalse()
        assertThat(state.categoryId).isEqualTo("home")

        actions.onSplit()
        actions.onUseOneCategory()
        assertThat(state.parts).isEmpty()
        assertThat(state.categoryId).isEqualTo("home")
    }

    @Test
    fun `there is an end to the parts`() {
        actions.onSplit()
        repeat(2 * MAX_PARTS) { actions.onAdd() }
        assertThat(state.parts).hasSize(MAX_PARTS)
        assertThat(state.canHaveMoreParts).isFalse()
    }

    @Test
    fun `transfers and corrected balances have no parts`() {
        assertThat(state.copy(type = TransactionType.TRANSFER).canBeSplit).isFalse()
        assertThat(state.copy(categoryId = SystemCategories.ADJUSTMENT_EXPENSE).canBeSplit).isFalse()
        actions.onSplit()
        assertThat(state.copy(type = TransactionType.TRANSFER).readParts()).isEmpty()
    }

    @Test
    fun `the parts survive as text, and anything else is none`() {
        val parts = listOf(PartInput("food", "40", "a \"b\""), PartInput(amount = null))
        assertThat(partInputsFromText(parts.toText())).isEqualTo(parts)
        assertThat(emptyList<PartInput>().toText()).isNull()
        assertThat(partInputsFromText(null)).isEmpty()
        assertThat(partInputsFromText("[{]")).isEmpty()
    }
}
