package com.youssefsolh.personalwallet.presentation.ask

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.byPerson
import com.youssefsolh.personalwallet.domain.question.AnswerQuestionUseCase
import com.youssefsolh.personalwallet.domain.question.CalendarDays
import com.youssefsolh.personalwallet.domain.question.NamedCard
import com.youssefsolh.personalwallet.domain.question.Question
import com.youssefsolh.personalwallet.domain.question.QuestionAnswer
import com.youssefsolh.personalwallet.domain.question.QuestionContext
import com.youssefsolh.personalwallet.domain.question.QuestionReader
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.repository.EntryHistory
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.sentence.NamedWallet
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.domain.util.Background
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.viewmodel.keepForm
import com.youssefsolh.personalwallet.presentation.viewmodel.keptForm
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone
import javax.inject.Inject

/** Reads a question, says what was understood, and answers that. The question is kept nowhere. */
@HiltViewModel
class AskViewModel @Inject constructor(
    private val answerQuestion: AnswerQuestionUseCase,
    private val getPeriods: GetPeriodsUseCase,
    private val walletRepository: WalletRepository,
    private val categoryRepository: CategoryRepository,
    private val debitCardRepository: DebitCardRepository,
    private val tagRepository: TagRepository,
    private val debtRepository: PersonDebtRepository,
    private val currencyRepository: CurrencyRepository,
    private val history: EntryHistory,
    private val savedState: SavedStateHandle,
    @Background private val background: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(AskUiState())
    val uiState: StateFlow<AskUiState> = _uiState.asStateFlow()

    /** The time of day, so tests can set it. */
    internal var now: () -> Long = System::currentTimeMillis

    private val reader = QuestionReader()
    private var job: Job? = null
    private var started = false

    /** Asks [text] at once when there is one, or what was asked before Android closed the app. */
    fun start(text: String, wording: SentenceWording?) {
        if (started) return
        started = true
        val kept = savedState.keptForm()
        _uiState.update { it.copy(text = (kept?.get(TEXT) ?: text).cutTo(QuestionReader.MAX_LENGTH)) }
        savedState.keepForm { mapOf(TEXT to _uiState.value.text, ASKED to _uiState.value.hasAsked.toString()) }
        val asks = kept?.get(ASKED)?.toBoolean() ?: text.isNotBlank()
        if (asks && wording != null) onAsk(wording)
    }

    fun onTextChanged(text: String) = _uiState.update { it.copy(text = text.cutTo(QuestionReader.MAX_LENGTH)) }

    fun onExample(text: String, wording: SentenceWording) {
        onTextChanged(text)
        onAsk(wording)
    }

    fun onAsk(wording: SentenceWording) = work {
        val things = things()
        val text = _uiState.value.text
        val question = withContext(background) { reader.read(text, wording.language, contextOf(things, wording)) }
        _uiState.update { it.copy(hasAsked = true, question = question, answer = null, things = things) }
        question?.let { answer(it) }
    }

    /** The user has changed what was understood. */
    fun onQuestionChanged(question: Question) {
        _uiState.update { it.copy(question = question) }
        work { answer(question) }
    }

    /** The screen came to the front. Something may have been noted or changed since. */
    fun onShown() {
        val question = _uiState.value.question ?: return
        work {
            _uiState.update { it.copy(things = things()) }
            answer(question)
        }
    }

    private fun work(block: suspend () -> Unit) {
        // Only the latest question may fill the screen
        job?.cancel()
        job = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Answering a question failed", e)
                _uiState.update { it.copy(hasAsked = true, answer = null, error = e.toUiText(R.string.ask_failed)) }
            }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private suspend fun answer(question: Question) {
        val answer = answerQuestion(question, now()).getOrThrow()
        _uiState.update { it.copy(answer = answer) }
    }

    private suspend fun things() = AskedThings(
        wallets = walletRepository.getAllWallets().first(),
        cards = debitCardRepository.getAllIncludingDeleted().first().filter { !it.isDeleted },
        categories = categoryRepository.getAllCategoriesIncludingDeleted().first().filter { !it.isDeleted && it.id !in SystemCategories.ids },
        tags = tagRepository.observeTags().first(),
        people = debtRepository.getAll().first().byPerson().map { it.name },
        calendar = CalendarDays(now(), TimeZone.getDefault(), getPeriods())
    )

    private suspend fun contextOf(things: AskedThings, wording: SentenceWording) = QuestionContext(
        now = now(),
        periods = getPeriods(),
        wallets = things.wallets.map { NamedWallet(it.id, it.name, it.currency) },
        cards = things.cards.map { NamedCard(it.id, it.name) },
        categories = things.categories.map { NamedCategory(it.id, wording.nameOf(it), it.type) },
        tags = things.tags.map { it.name },
        people = things.people,
        descriptions = (history.descriptions(TransactionType.EXPENSE) + history.descriptions(TransactionType.INCOME)).map { it.description },
        defaultCurrency = currencyRepository.getAllCurrencies().first().firstOrNull { it.isDefault }?.code,
        monthFirst = wording.monthFirst
    )

    private companion object {
        const val TAG = "AskViewModel"
        const val TEXT = "text"
        const val ASKED = "asked"
    }
}

/** What a question can be about, to choose from and to show names for. */
data class AskedThings(
    val wallets: List<Wallet> = emptyList(),
    val cards: List<DebitCard> = emptyList(),
    val categories: List<Category> = emptyList(),
    val tags: List<UsedTag> = emptyList(),
    val people: List<String> = emptyList(),
    val calendar: CalendarDays? = null
)

data class AskUiState(
    val text: String = "",
    /** Something has been asked since the page was opened. */
    val hasAsked: Boolean = false,
    /** What was understood. Null when it was not. */
    val question: Question? = null,
    val answer: QuestionAnswer? = null,
    val things: AskedThings = AskedThings(),
    val isLoading: Boolean = false,
    val error: UiText? = null
) {
    val isNotUnderstood: Boolean get() = hasAsked && question == null && !isLoading && error == null
}
