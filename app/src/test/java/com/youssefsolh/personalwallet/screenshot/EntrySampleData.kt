package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.ReadSentence
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.filledWith
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCategoryUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import com.youssefsolh.personalwallet.presentation.viewmodel.CategoryListUiState
import java.math.BigDecimal

/** Fixed data for the pictures of the transaction form and of the categories. */
object EntrySampleData {

    private const val DAY = 24L * 60 * 60 * 1000

    private fun own(id: String, name: String, icon: String, color: String, parent: String? = null) = Category(
        id = id, name = name, icon = icon, color = color, type = TransactionType.EXPENSE, isCustom = true, parentId = parent,
        createdAt = SampleData.NOW, updatedAt = SampleData.NOW
    )

    private val climbing = own("c-climbing", "Climbing", "🧗", "#009688")
    private val shoes = own("c-shoes", "Shoes and rope", "🥾", "#009688", parent = climbing.id)
    private val nightBus = own("c-night-bus", "Night bus", "🚌", "#2196F3", parent = "expense_transport")

    private val builtIn = DefaultCategories.getDefaultCategories()
    val expense = builtIn.filter { it.type == TransactionType.EXPENSE } + climbing + shoes + nightBus
    private val income = builtIn.filter { it.type == TransactionType.INCOME }

    private fun past(description: String, amount: String, category: String, wallet: String, vararg daysAgo: Int) = daysAgo.map {
        PastEntry(
            type = TransactionType.EXPENSE, description = description, categoryId = category, walletId = wallet,
            amount = BigDecimal(amount), timestamp = SampleData.NOW - it * DAY, createdAt = SampleData.NOW - it * DAY
        )
    }

    private val habits = EntryHabits(
        past("Coffee", "3.50", "expense_coffee", "w4", 0, 1, 2, 4, 5) +
            past("", "2.90", "expense_transport", "w4", 0, 1, 3) +
            past("Lunch at work", "9.80", "expense_food", "w1", 1, 5, 8) +
            past("Weekly shop", "84.30", "expense_groceries", "w1", 2, 9) +
            past("Night bus home", "4.10", nightBus.id, "w4", 6),
        now = SampleData.NOW
    )

    /** The first time someone opens it: nothing is known about them yet. */
    val empty = AddTransactionUiState(
        recordId = "new",
        categories = expense,
        allWallets = SampleData.wallets,
        areWalletsLoaded = true,
        sourceWalletId = "w4"
    )

    val withSuggestions = empty.copy(habits = habits)

    /** The amount and a category are in, and a description is being typed that has been used before. */
    val typing = withSuggestions.copy(
        amount = "3.80",
        categoryId = "expense_coffee",
        description = "Lun",
        byHand = ByHand(amount = true, description = true, category = true)
    ).let { state -> state.copy(matches = past("Lunch at work", "9.80", "expense_food", "w1", 1).mapNotNull(state::suggestionFrom)) }

    val sentence = withSuggestions.copy(sentence = "Lunch with Kim 12.50 yesterday #holiday")

    /** What that sentence fills in. */
    val understood = sentence.filledWith(
        ReadSentence(
            amount = BigDecimal("12.50"), day = LocalDays.number(System.currentTimeMillis()) - 1, description = "Lunch with Kim", tags = listOf("holiday")
        ),
        categoryId = "expense_food"
    )

    /** The amount could be either, and the day has not come yet. */
    val understoodInPart = withSuggestions.copy(sentence = "Lunch 10 or 12 tomorrow").filledWith(ReadSentence(description = "Lunch 10 or 12 tomorrow", isInFuture = true), categoryId = null)

    /** In Russian. The dinars can be those of several countries. */
    val russianSentence = withSuggestions.copy(sentence = "обед с Кирой 12,50 вчера наличные #отпуск")
    val russianUnderstood = russianSentence.filledWith(
        ReadSentence(
            amount = BigDecimal("12.50"), day = LocalDays.number(System.currentTimeMillis()) - 1, description = "обед с Кирой", tags = listOf("отпуск")
        ),
        categoryId = "expense_food"
    )
    val unclearCurrency = withSuggestions.copy(sentence = "такси из аэропорта 3000 динар").filledWith(
        ReadSentence(amount = BigDecimal("3000"), isCurrencyUnclear = true, description = "такси из аэропорта"), categoryId = "expense_transport"
    )

    val sentenceAboutTransfer = sentence.copy(
        sentence = "Sent 50 to savings", sentenceNote = uiText(R.string.sentence_is_transfer, uiText(R.string.type_transfer))
    )

    val transfer = empty.copy(
        type = TransactionType.TRANSFER,
        categories = emptyList(),
        amount = "200",
        sourceWalletId = "w1",
        destinationWalletId = "w2",
        byHand = ByHand(amount = true, wallet = true)
    )

    /** Into euros, which shows what will arrive. */
    val transferBetweenCurrencies = transfer.copy(
        destinationWalletId = "w3",
        currencies = listOf(SampleData.usd, SampleData.eur)
    )

    /** The bank had another rate than the app, and wanted something for it. The money is to come back. */
    val editedTransfer = transferBetweenCurrencies.copy(
        recordId = "moved",
        isEditMode = true,
        stored = Transaction(
            id = "moved", amount = BigDecimal("200.00"), type = TransactionType.TRANSFER, description = "Hotel for Maya",
            categoryId = SystemCategories.TRANSFER, fromWalletId = "w1", toWalletId = "w3", isDebt = true, destinationAmount = BigDecimal("181.40")
        ),
        amount = "200.00",
        receivedInput = "180.90",
        fee = "1.50",
        description = "Hotel for Maya",
        isDebt = true
    )

    /** An entry of March, under a category that is not among the most used ones. */
    val editing = withSuggestions.copy(
        recordId = "t1",
        isEditMode = true,
        canBeRepeated = true,
        amount = "46.00",
        description = "New rope",
        categoryId = shoes.id,
        sourceWalletId = "w1",
        timestamp = SampleData.NOW
    )

    val categoryUse = habits.categoryUse

    val categoryList = CategoryListUiState(expense = expense, income = income, isLoading = false)

    /** A subcategory of a built-in category. */
    val subcategory = AddCategoryUiState(
        isEditMode = true,
        name = nightBus.name,
        icon = nightBus.icon,
        color = nightBus.color,
        parentId = nightBus.parentId,
        possibleParents = expense.filter { it.parentId == null }
    )
}
