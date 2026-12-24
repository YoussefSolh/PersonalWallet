package com.youssefsolh.personalwallet.presentation.people

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.util.StatementPictures
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.StatementMaker
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.screenshot.PeopleSamples
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import java.text.Bidi
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

/** What another person gets to read: the words, the picture, and how the two are chosen and handed over. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatementTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun use(language: AppLanguage) {
        val direction = if (language == AppLanguage.ARABIC) "ldrtl" else "ldltr"
        RuntimeEnvironment.setQualifiers("+${language.tag}-$direction")
        Locale.setDefault(if (language == AppLanguage.ENGLISH) Locale.US else Locale.forLanguageTag(language.tag))
    }

    private fun words(units: Map<String, MoneyUnit> = PeopleSamples.statement.units) = StatementWords(context, units)

    private fun textOf(state: StatementUiState): String = words().let { it.textOf(it.linesOf(state.statement!!)) }

    // The words

    @Test
    fun `the message says what is open, and what that is made of`() {
        assertThat(textOf(PeopleSamples.statement)).isEqualTo(
            """
            Sam
            As of Mar 15, 2026

            Still to be paid back by Sam: ${'$'}176.50
            Difference between ${'$'}200.50 and ${'$'}24.00

            Lent to Sam
            • Dec 30, 2025: ${'$'}200.00
               Due on Apr 4, 2026
               2 earlier payments: ${'$'}30.00
               Paid back on Feb 3, 2026: ${'$'}20.00
               Paid back on Feb 17, 2026: ${'$'}20.00
               Paid back on Mar 3, 2026: ${'$'}20.00
               Open: ${'$'}110.00
            • Feb 13, 2026 · Concert tickets: ${'$'}120.00
               Due on Mar 13, 2026
               Paid back on Mar 10, 2026: ${'$'}45.00
               Open: ${'$'}75.00
            • Mar 12, 2026 · Lunch: ${'$'}15.50

            Borrowed from Sam
            • Mar 5, 2026 · Taxi home: ${'$'}24.00
            """.trimIndent()
        )
    }

    @Test
    fun `settled debts and descriptions are in it as the user wishes`() {
        val settled = textOf(PeopleSamples.statement.copy(settledChoice = true))
        assertThat(settled).contains("• Nov 15, 2025 · Books: $40.00\n   Paid back on Dec 9, 2025: $40.00\n   Settled")

        val without = textOf(PeopleSamples.statement.copy(settledChoice = true, withDescriptions = false))
        listOf("Books", "Concert", "Lunch", "Taxi").forEach { assertThat(without).doesNotContain(it) }
        assertThat(without).contains("• Nov 15, 2025: $40.00")
    }

    @Test
    fun `with nothing open the message says so and shows what was paid back`() {
        val text = textOf(PeopleSamples.statementSettled)
        assertThat(text).startsWith("Lena\nAs of Mar 15, 2026\n\nEverything is paid back\n\nLent to Lena\n")
        assertThat(text).endsWith("Settled")
    }

    @Test
    fun `every currency has a line of its own, and none is converted`() {
        val text = textOf(PeopleSamples.statementSeveralCurrencies)
        assertThat(text).contains("Still to be paid back by Noor: €50.00")
        assertThat(text).contains("Still to be paid back by Noor: Pts\u00A0300")
        assertThat(text).contains("Still to be paid back to Noor: $18.00")
        assertThat(text).doesNotContain("Difference")
    }

    @Test
    fun `when both owe the same nobody has to pay`() {
        val even = listOf(debt("a", "20.00"), debt("b", "20.00").let { it.copy(debt = it.debt.copy(direction = BORROWED)) })
        val statement = StatementMaker.make(even.withPerson("Sam")!!, SampleData.NOW, withSettled = false)
        val lines = words().linesOf(statement)
        assertThat(lines.map { it.text }).contains("Both owe the same, so nobody has to pay")
    }

    @Test
    fun `from right to left every line begins on the right, and names keep their own direction`() {
        use(AppLanguage.ARABIC)
        val lines = textOf(PeopleSamples.statement).lines().filter { it.isNotEmpty() }
        assertThat(lines.all { it.startsWith("\u200F") }).isTrue()
        assertThat(lines.first()).isEqualTo("\u200F\u200ESam\u200E\u200F")
        assertThat(lines.single { "Taxi" in it }).contains(" – \u200ETaxi home\u200E\u200F: ")
    }

    /** Android, and with it many messengers, puts pieces in the wrong order when one direction is inside another. */
    @Test
    fun `no line needs more than two directions at once`() {
        AppLanguage.entries.forEach { language ->
            use(language)
            listOf(PeopleSamples.statement, PeopleSamples.statementInArabic, PeopleSamples.statementSeveralCurrencies).forEach { state ->
                textOf(state).lines().filter { it.isNotEmpty() }.forEach { line ->
                    val bidi = Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
                    assertWithMessage("$language: $line").that(line.indices.maxOf(bidi::getLevelAt)).isAtMost(2)
                    assertWithMessage("$language: $line").that(line.none { it in '\u2066'..'\u2069' }).isTrue()
                }
            }
        }
    }

    @Test
    fun `an Arabic name does not turn an English line around, and plain English has no hidden signs`() {
        val lines = textOf(PeopleSamples.statementInArabic).lines()
        assertThat(lines.first()).isEqualTo("\u200E\u200Fسامي\u200F\u200E")
        assertThat(lines).contains("\u200ELent to \u200Fسامي\u200F\u200E")
        assertThat(textOf(PeopleSamples.statement).none { it.category == CharCategory.FORMAT }).isTrue()
    }

    private fun debt(id: String, amount: String, paid: List<String> = emptyList(), description: String = "", name: String = "Sam") =
        PersonDebtWithPayments(
            PersonDebt(
                id = id, person = name, direction = LENT, amount = BigDecimal(amount), currency = "USD", description = description,
                date = SampleData.NOW, dueDate = SampleData.NOW + 300 * LocalDays.DAY_MILLIS, transactionId = "wallet", createdAt = 1
            ),
            paid.mapIndexed { index, part -> DebtPayment("$id-$index", id, BigDecimal(part), date = SampleData.NOW) }
        )

    @Test
    fun `the longest message still fits into every messenger, in every language`() {
        val most = "999999999999999.99"
        val name = "ن".repeat(200)
        val debts = List(200) { debt("$it", most, paid = List(it % 5) { "0.01" }, description = "x".repeat(500), name = name) } +
            List(200) { debt("paid $it", most, paid = listOf(most), description = "y".repeat(500), name = name) }
        val person = debts.withPerson(name)!!
        AppLanguage.entries.forEach { language ->
            use(language)
            val lines = words().linesOf(StatementMaker.make(person, SampleData.NOW, withSettled = true))
            // Telegram takes 4,096 characters
            assertWithMessage("$language").that(words().textOf(lines).length).isAtMost(4_000)
        }
    }

    @Test
    fun `every language has its own words for all of it`() {
        val english = words().linesOf(PeopleSamples.statement.copy(settledChoice = true).statement!!).map { it.text }
        AppLanguage.entries.filter { it != AppLanguage.ENGLISH }.forEach { language ->
            use(language)
            val lines = words().linesOf(PeopleSamples.statement.copy(settledChoice = true).statement!!)
            assertWithMessage("$language").that(lines).hasSize(english.size)
            // Only the name and the days with a description can be the same
            val same = lines.filter { it.kind != StatementLine.Kind.DEBT }.map { it.text }.filter { it in english && it != "Sam" }
            assertWithMessage("$language").that(same).isEmpty()
        }
    }

    // The picture

    @Test
    fun `the picture is as wide as a phone and as long as it needs to be, on white`() {
        val words = words()
        val short = StatementPainter.paint(words.linesOf(PeopleSamples.statementSettled.statement!!), isRightToLeft = false)
        val long = StatementPainter.paint(words.linesOf(PeopleSamples.statement.statement!!), isRightToLeft = false)
        assertThat(short.width).isEqualTo(1080)
        assertThat(long.width).isEqualTo(1080)
        assertThat(long.height).isGreaterThan(short.height)
        assertThat(short.getPixel(5, 5)).isEqualTo(Color.WHITE)
        assertThat(long.getPixel(1075, long.height - 5)).isEqualTo(Color.WHITE)
        assertThat(inkIn(long, 0 until 1080)).isGreaterThan(1_000)
    }

    /** How many points of the picture are not white, in these columns. */
    private fun inkIn(picture: Bitmap, columns: IntRange): Int =
        columns.sumOf { x -> (0 until picture.height).count { y -> picture.getPixel(x, y) != Color.WHITE } }

    @Test
    fun `nothing is drawn over the edge, not even the longest amount`() {
        val huge = debt("a", "999999999999999.99", paid = listOf("0.01"), description = "W".repeat(40), name = "W".repeat(60))
        val lines = words().linesOf(StatementMaker.make(listOf(huge).withPerson("W".repeat(60))!!, SampleData.NOW, withSettled = false))
        listOf(false, true).forEach { rightToLeft ->
            val picture = StatementPainter.paint(lines, rightToLeft)
            assertThat(inkIn(picture, 0 until 60)).isEqualTo(0)
            assertThat(inkIn(picture, 1020 until 1080)).isEqualTo(0)
        }
    }

    // The choice

    private val dispatcher = StandardTestDispatcher()
    private val debts = MutableStateFlow(PeopleSamples.person.person!!.debts)
    private val repository: PersonDebtRepository = mockk { coEvery { getAll() } returns debts }
    private val currencies: CurrencyRepository = mockk { every { getAllCurrencies() } returns flowOf(listOf(SampleData.usd)) }
    private val pictures: StatementPictures = mockk()

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        StatementViewModel(repository, currencies, pictures, savedState).also { it.start("Sam") }

    private fun test(block: suspend kotlinx.coroutines.test.TestScope.() -> Unit) {
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) { block() }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `settled debts are left out until the user wants them, and the choice survives a break`() = test {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.hasSettled).isTrue()
        assertThat(viewModel.uiState.value.hasDescriptions).isTrue()
        assertThat(viewModel.uiState.value.statement!!.lent.debts.none { it.isSettled }).isTrue()

        viewModel.onWithSettledChanged(true)
        viewModel.onWithDescriptionsChanged(false)
        viewModel.onAsPictureChanged(true)
        val again = viewModel(savedState)
        advanceUntilIdle()
        val state = again.uiState.value
        assertThat(state.statement!!.lent.debts.count { it.isSettled }).isEqualTo(1)
        assertThat(state.statement!!.lent.debts.all { it.description.isEmpty() }).isTrue()
        assertThat(state.asPicture).isTrue()
    }

    @Test
    fun `when nothing is open the settled debts are what there is to tell`() = test {
        debts.value = PeopleSamples.person.person!!.settled
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.withSettled).isTrue()
        assertThat(viewModel.uiState.value.statement!!.lent.debts).hasSize(1)
    }

    @Test
    fun `without debts there is no summary`() = test {
        debts.value = emptyList()
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.loadError).isEqualTo(UiText.Resource(R.string.error_debt_not_found))
    }

    @Test
    fun `a picture is handed over once, and a failure is said`() = test {
        val address = Uri.parse("content://app/summary.png")
        coEvery { pictures.save(any()) } returns Result.success(address) andThen Result.failure(IllegalStateException("full"))
        val picture = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.preparePicture(picture)
        viewModel.preparePicture(picture)
        advanceUntilIdle()
        coVerify(exactly = 1) { pictures.save(picture) }
        assertThat(viewModel.uiState.value.readyPicture).isEqualTo(address)
        viewModel.onPictureShared()
        assertThat(viewModel.uiState.value.readyPicture).isNull()

        viewModel.preparePicture(picture)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.statement_picture_failed))
    }
}
