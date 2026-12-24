package com.youssefsolh.personalwallet.presentation.planning

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.usecase.GetUpcomingUseCase
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.navigation.RecurringRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigDecimal

/** What Home says about bills that are due. */
class BillNoticeTest {

    @get:Rule
    val time = FixedTime()

    @get:Rule
    val folder = TemporaryFolder()

    private val store = InMemoryWalletStore()
    private val dailyWork = FakeDailyWork()
    private val categories: CategoryRepository = mockk()
    private var now = time.at("2026-03-15T10:00")
    private val notice by lazy {
        BillNotice(
            GetUpcomingUseCase(store.recurringRepository, categories, store.walletRepository, dailyWork),
            PreferenceDataStoreFactory.create { File(folder.root, "settings.preferences_pb") },
            dailyWork
        ).apply { now = { this@BillNoticeTest.now } }
    }

    @Before
    fun setup() {
        coEvery { categories.getAllCategoriesIncludingDeleted() } returns flowOf(emptyList())
    }

    private fun rule(id: String, start: String, asksFirst: Boolean = true) {
        store.recurring[id] = RecurringTransaction(
            id = id, amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = id, categoryId = "home",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at(start),
            asksFirst = asksFirst
        )
    }

    @Test
    fun `there is nothing to say while nothing is due`() = runBlocking {
        rule("rent", "2026-03-16")
        rule("salary", "2026-03-15", asksFirst = false)
        assertThat(notice.observe().first()).isNull()
    }

    @Test
    fun `one bill is named and opened directly`() = runBlocking {
        rule("Rent", "2026-03-15T18:00")
        assertThat(notice.observe().first()).isEqualTo(
            HomeNotice(
                importance = HomeNotice.Importance.DUE,
                title = uiText(R.string.notice_bill_title, UiText.Plain("Rent")),
                text = uiText(R.string.bill_due_today),
                actionLabel = uiText(R.string.notice_bill_action),
                destination = BillRoute("Rent")
            )
        )
    }

    @Test
    fun `several bills are counted, with the day of the oldest`() = runBlocking {
        rule("Rent", "2026-03-15")
        rule("Power", "2026-03-08")
        with(notice.observe().first()!!) {
            assertThat(title).isEqualTo(uiText(R.string.notice_bills_title, 2))
            assertThat(text).isEqualTo(uiText(R.string.notice_bills_text, "8 Mar 2026"))
            assertThat(destination).isEqualTo(RecurringRoute)
        }
    }

    @Test
    fun `once closed it comes back with the next bill`() = runBlocking {
        rule("Rent", "2026-03-15")
        notice.onDismissed()
        assertThat(notice.observe().first()).isNull()
        now = time.at("2026-03-20T10:00")
        assertThat(notice.observe().first()).isNull()

        rule("Power", "2026-03-20")
        assertThat(notice.observe().first()?.title).isEqualTo(uiText(R.string.notice_bills_title, 2))

        // The next month is a new date of the same bill
        notice.onDismissed()
        store.recurring.remove("Power")
        store.recurring["Rent"] = store.recurring.getValue("Rent").copy(nextIndex = 1)
        now = time.at("2026-04-15T10:00")
        assertThat(notice.observe().first()?.title).isEqualTo(uiText(R.string.notice_bill_title, UiText.Plain("Rent")))
    }

    @Test
    fun `after a long time it leads to the question about everything`() = runBlocking {
        rule("salary", "2026-03-15", asksFirst = false)
        dailyWork.times.value = DailyWorkTimes(last = time.at("2025-03-15"))
        with(notice.observe().first()!!) {
            assertThat(title).isEqualTo(uiText(R.string.notice_backlog_title))
            assertThat(destination).isEqualTo(RecurringRoute)
        }
    }
}
