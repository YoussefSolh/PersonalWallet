package com.youssefsolh.personalwallet.presentation.ask

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.question.AnswerQuestionUseCase
import com.youssefsolh.personalwallet.domain.question.AverageStep
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionAnswer
import com.youssefsolh.personalwallet.domain.question.QuestionContext
import com.youssefsolh.personalwallet.domain.question.QuestionKind
import com.youssefsolh.personalwallet.domain.question.QuestionPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionReader
import com.youssefsolh.personalwallet.domain.question.toFilter
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import com.youssefsolh.personalwallet.testutil.afterProcessDeath
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AskViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryWalletStore()
    private val answerQuestion: AnswerQuestionUseCase = mockk()
    private val categories: CategoryRepository = mockk()
    private val history: EntryHistory = mockk()
    private val asked = mutableListOf<Question>()
    private val wording = SentenceWording("en")

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("Visa", "10")
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns
            flowOf(listOf(Category(id = "food", name = "Food", icon = "", color = "", type = TransactionType.EXPENSE)))
        coEvery { history.descriptions(any()) } returns emptyList()
        coEvery { answerQuestion(any(), any()) } answers {
            asked += firstArg<Question>()
            Result.success(QuestionAnswer.Total(BigDecimal.TEN, store.currencies.getValue("USD").unit, count = 1))
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) = AskViewModel(
        answerQuestion, GetPeriodsUseCase(FakePeriodSettings()), store.walletRepository, categories, store.debitCards, store.tagRepository,
        store.personDebtRepository, store.currencyRepository, history, savedState, dispatcher
    )

    @Test
    fun `a question from the search is asked at once, and what was understood can be changed`() = runTest {
        val viewModel = viewModel()
        viewModel.start("How much did I spend on food?", wording)
        advanceUntilIdle()
        assertThat(asked).containsExactly(Question(QuestionKind.SUM, categoryId = "food"))
        assertThat(viewModel.uiState.value.answer).isNotNull()

        viewModel.onQuestionChanged(Question(QuestionKind.COUNT, categoryId = "food"))
        advanceUntilIdle()
        assertThat(asked.last().kind).isEqualTo(QuestionKind.COUNT)
    }

    @Test
    fun `what is not understood gets no answer`() = runTest {
        val viewModel = viewModel()
        viewModel.start("", wording)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isNotUnderstood).isFalse()
        viewModel.onTextChanged("What is the weather like?")
        viewModel.onAsk(wording)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isNotUnderstood).isTrue()
        assertThat(asked).isEmpty()
    }

    @Test
    fun `a failure is said, and the next question is answered`() = runTest {
        coEvery { answerQuestion(any(), any()) } returns Result.failure(IllegalStateException()) andThen
            Result.success(QuestionAnswer.Total(BigDecimal.TEN, store.currencies.getValue("USD").unit, count = 1))
        val viewModel = viewModel()
        viewModel.start("my balance", wording)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.error).isNotNull()
        viewModel.onAsk(wording)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.error).isNull()
        assertThat(viewModel.uiState.value.answer).isNotNull()
    }

    @Test
    fun `the question comes back after Android has closed the app`() = runTest {
        val savedState = SavedStateHandle()
        viewModel(savedState).run {
            start("", wording)
            onTextChanged("my balance")
            onAsk(wording)
        }
        advanceUntilIdle()
        asked.clear()
        val again = viewModel(savedState.afterProcessDeath())
        again.start("", wording)
        advanceUntilIdle()
        assertThat(again.uiState.value.text).isEqualTo("my balance")
        assertThat(asked.single().kind).isEqualTo(QuestionKind.BALANCE)
    }

    /** Whatever the page offers has to work, with the names that the categories have in that language. */
    @Test
    fun `every example is understood in every language`() {
        val wanted = listOf(QuestionKind.SUM, QuestionKind.BIGGEST, QuestionKind.AVERAGE, QuestionKind.COMPARE, QuestionKind.BALANCE)
        for (language in listOf("en", "ar", "es", "fr", "pt", "in", "hi", "bn", "zh", "ru")) {
            RuntimeEnvironment.setQualifiers("+$language")
            val context = RuntimeEnvironment.getApplication()
            val named = DefaultCategories.getDefaultCategories().map { NamedCategory(it.id, builtInCategoryNameRes(it.id)?.let(context::getString) ?: it.name, it.type) }
            val questions = EXAMPLES.map { QuestionReader().read(context.getString(it), language, QuestionContext(now = 1_797_426_000_000L, categories = named)) }
            assertWithMessage(language).that(questions.map { it?.kind }).isEqualTo(wanted)
            assertWithMessage(language).that(questions.first()!!.categoryId).isNotNull()
            assertWithMessage(language).that(questions[2]!!.per).isEqualTo(AverageStep.WEEK)
            assertThat(context.getString(R.string.ask_title)).isNotEmpty()
        }
    }

    /** The sum of the list has to be the number of the answer. */
    @Test
    fun `the list behind an answer finds just what was counted`() {
        val categories = listOf("food", "cafes").map {
            Category(id = it, name = it, icon = "", color = "", type = TransactionType.EXPENSE, parentId = "food".takeIf { _ -> it == "cafes" })
        }
        val period = QuestionPeriod(20_500, 20_530)
        val questions = listOf(
            Question(QuestionKind.SUM, categoryId = "food", period = period),
            Question(QuestionKind.SUM, text = "food", walletId = "w"),
            Question(QuestionKind.SUM, tag = "Rome", debitCardId = "card", type = TransactionType.INCOME),
            Question(QuestionKind.COUNT, type = null, period = period)
        )
        for (question in questions) {
            val spellings = if (question.tag == null) emptySet() else setOf("rome")
            val list: TransactionFilter = question.toRoute().toFilters().toFilter("", categories, { it.name }, "Transfer fee", Periods(), LocalDays.start(20_530), spellings)
            assertThat(list).isEqualTo(question.toFilter(question.period, categories, spellings))
        }
    }
}
