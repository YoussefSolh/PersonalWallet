package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.CardRemindersUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetRemindersUseCase
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringViewModel
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import com.youssefsolh.personalwallet.testutil.finish
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RestoredCardRulesTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val app by lazy { AppWithoutScreens(folder.newFolder()) }
    private val day = 24L * 60 * 60 * 1000

    @After
    fun tearDown() = app.close()

    private suspend fun rule(asks: Boolean = false): RecurringTransaction {
        app.addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        app.createWallet("Bank", BigDecimal(100), "USD")
        val bank = app.wallets.getAllWallets().first().single()
        val card = app.debitCards.add(bank.id, "Visa", null).getOrThrow()
        val rule = RecurringTransaction(
            id = "r", amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = "Music", categoryId = "expense_other",
            fromWalletId = bank.id, toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
            startDate = System.currentTimeMillis() - 1000, asksFirst = asks, debitCardId = card.id
        )
        app.recurring.insert(rule)
        return rule
    }

    @Test
    fun `restored rule books once with the restored card, and undo brings the first one back`() = runBlocking<Unit> {
        val before = rule()
        val backup = BackupFormat.decode(BackupFormat.encode(app.backups.createBackup().getOrThrow()))
        app.backups.restoreBackup(backup).getOrThrow()
        val restored = app.recurring.getAll().first().single()
        val card = app.debitCards.usable().single()
        assertThat(restored.debitCardId).isEqualTo(card.id)
        assertThat(card.id).isNotEqualTo(before.debitCardId)
        app.addDue(System.currentTimeMillis()).getOrThrow()
        app.addDue(System.currentTimeMillis()).getOrThrow()
        val rows = app.rows("SELECT debitCardId, fromWalletId FROM transactions WHERE userId NOT LIKE 'replaced%' AND isDeleted = 0")
        assertThat(rows).hasSize(1)
        assertThat(rows.single()["debitCardId"]).isEqualTo(card.id)
        app.backups.undoRestore().getOrThrow()
        assertThat(app.recurring.getAll().first().single().debitCardId).isEqualTo(before.debitCardId)
        assertThat(app.debitCards.usable().single().id).isEqualTo(before.debitCardId)
        assertThat(app.wallets.getAllWallets().first().single().balance.compareTo(BigDecimal(100))).isEqualTo(0)
    }

    @Test
    fun `another amount while the card is off keeps the card`() = runBlocking<Unit> {
        val rule = rule()
        app.recurring.update(rule.copy(nextIndex = 1))
        app.debitCards.edit(rule.debitCardId!!, "Visa", null, isActive = false).getOrThrow()
        val categories: GetCategoriesUseCase = GetCategoriesUseCase(app.categories)
        Dispatchers.setMain(Dispatchers.Unconfined)
        val model = EditRecurringViewModel(
            app.recurring, categories, GetAllWalletsUseCase(app.wallets), app.debitCards, app.saveRule, app.addDue, app.reminders, SavedEntries()
        )
        try {
            model.start("r")
            withTimeout(10_000) { model.uiState.first { !it.isLoading } }
            model.onAmountChanged("12")
            model.save()
            withTimeout(10_000) { model.uiState.first { it.isDone } }
        } finally {
            model.finish()
            Dispatchers.resetMain()
        }
        assertThat(app.recurring.getById("r")!!.debitCardId).isEqualTo(rule.debitCardId)
    }

    @Test
    fun `a bill of today is told of when it arrives after the run of today`() = runBlocking<Unit> {
        rule(asks = true)
        val cards: CardRemindersUseCase = mockk { coEvery { notified(any(), any()) } returns emptyList() }
        val get = GetRemindersUseCase(app.recurring, app.debts, cards)
        val now = System.currentTimeMillis()
        val today = LocalDays.number(now)
        val told = get(now, today, ReminderSettings()).getOrThrow() + get(now + day, today, ReminderSettings()).getOrThrow()
        assertThat(told).hasSize(1)
    }

    @Test
    fun `one odd setting does not make a backup unreadable`() = runBlocking<Unit> {
        val text = BackupFormat.encode(BackupData(wallets = emptyList(), transactions = emptyList(), categories = emptyList()))
        fun with(reminders: String) = runCatching { BackupFormat.decode(text.replace("\"reminders\":null", "\"reminders\":$reminders")) }.isSuccess
        val results = listOf("{}", "{\"bills\":null}", "{\"morningTime\":99999}", "{\"morningTime\":540.5}", "{\"bills\":\"off\"}", "[]").associateWith { with(it) }
        assertThat(results.filterValues { !it }.keys).isEmpty()
    }
}
