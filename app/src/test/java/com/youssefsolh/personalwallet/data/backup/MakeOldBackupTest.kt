package com.youssefsolh.personalwallet.data.backup

import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.domain.model.*
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.TestPhone
import com.youssefsolh.personalwallet.testutil.put
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class MakeOldBackupTest {
    @get:Rule val space = TemporaryFolder()

    @Test
    fun make() = runBlocking {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        val card = FakeDocuments.install(File(space.root, "card"))
        val phone = TestPhone("old", File(space.root, "old"), 1_798_101_015_000L)
        fun n(s: String) = BigDecimal(s)
        val day = 24L * 3600_000
        val t = 1_797_000_000_000L
        fun wallet(id: String, name: String, currency: String, opening: String, balance: String, kind: WalletKind = WalletKind.NORMAL) =
            Wallet(id, name, n(balance), currency, createdAt = t, updatedAt = t, openingBalance = n(opening), kind = kind)
        fun entry(id: String, i: Int, amount: String, type: TransactionType, text: String, category: String, from: String?, to: String?, currency: String = "USD", rate: String = "1") =
            Transaction(id, n(amount), type, text, category, from, to, timestamp = t + i * day, createdAt = t + i, updatedAt = t + i,
                originalCurrency = currency, defaultCurrency = "USD", amountInDefaultCurrency = n(amount).multiply(n(rate)), exchangeRate = n(rate))
        val pictures = listOf("The receipt from the market", "The letter about the loan").map { it.toByteArray() }
        val data = BackupData(
            wallets = listOf(
                wallet("pocket", "Pocket", "USD", "100.00", "1897.10"),
                wallet("bank", "Bank", "EUR", "50.00", "140.00"),
                wallet("goal", "Holiday", "USD", "0", "200.00", WalletKind.SAVINGS).copy(goalAmount = n("900.00"), goalDate = t + 300 * day, isInTotal = false),
                wallet("card", "Card", "USD", "0", "-30.00", WalletKind.CARD).copy(creditLimit = n("1000.00"), statementDay = 5, dueDay = 20)
            ),
            transactions = listOf(
                entry("salary", 1, "2200.00", TransactionType.INCOME, "Salary", "work", null, "pocket").copy(isChecked = true),
                entry("market", 2, "40.90", TransactionType.EXPENSE, "Market", "fruit", "pocket", null).copy(
                    parts = listOf(TransactionPart("fruit", n("30.90")), TransactionPart("house", n("10.00"), "Soap")), tags = listOf("Party", "عيد")),
                entry("change", 3, "100.00", TransactionType.TRANSFER, "", "transfer", "pocket", "bank").copy(destinationAmount = n("90.00")),
                entry("fee", 3, "2.00", TransactionType.EXPENSE, "", "house", "pocket", null).copy(relatedTransactionId = "change"),
                entry("aside", 4, "200.00", TransactionType.TRANSFER, "", "transfer", "pocket", "goal").copy(destinationAmount = n("200.00")),
                entry("shoes", 5, "30.00", TransactionType.EXPENSE, "Shoes", "house", "card", null).copy(importId = "import 1"),
                entry("lent", 6, "60.00", TransactionType.EXPENSE, "", "debt_lent", "pocket", null)
            ),
            categories = listOf(
                Category("work", "Work at home", "💼", "#4CAF50", TransactionType.INCOME, isCustom = true, createdAt = t, updatedAt = t),
                Category("house", "House and garden", "🏡", "#4CAF50", TransactionType.EXPENSE, isCustom = true, createdAt = t, updatedAt = t),
                Category("fruit", "Fruit", "🍐", "#FF9800", TransactionType.EXPENSE, isCustom = true, createdAt = t, updatedAt = t, parentId = "house")
            ),
            currencies = listOf(
                Currency("USD", "US Dollar", "$", isDefault = true, createdAt = t, updatedAt = t),
                Currency("EUR", "Euro", "€", n("1.1"), isManualRate = true, createdAt = t, updatedAt = t, secondRate = n("1.2"))
            ),
            budgets = listOf(
                Budget("b1", "house", n("300.00"), "USD", t, t, BudgetPeriod.TWO_WEEKS, startDate = t, carriesOver = true),
                Budget("b2", Budget.ALL_SPENDING, n("900.00"), "USD", t, t)
            ),
            recurring = listOf(
                RecurringTransaction("r1", n("15.00"), TransactionType.EXPENSE, "Phone", "house", "pocket", null, RecurrenceFrequency.MONTHLY, t + 60 * day, createdAt = t, updatedAt = t, asksFirst = true)
            ),
            personDebts = listOf(PersonDebt("d", "Sam", DebtDirection.LENT, n("60.00"), "USD", "For the train", t + 6 * day, t + 90 * day, "lent", t, t)),
            debtPayments = listOf(DebtPayment("p", "d", n("10.00"), t + 7 * day, null, t)),
            attachments = listOf(phone.photoStore.put(pictures[0], "market"), phone.photoStore.put(pictures[1], "d")).map { it.copy(createdAt = t) },
            timestamp = t
        )
        phone.repository.restoreBackup(data).getOrThrow()
        phone.chooseFolder(card.tree)
        assertThat(phone.backUp()).isEqualTo(AutoBackupRun.Outcome.DONE)

        val out = File("build/outputs/roborazzi").apply { mkdirs() }
        fun save(name: String, content: ByteArray) = File(out, "old~${name}_actual.png").writeBytes(content)
        card.names.filter { it.startsWith("wallet-backup-2") }.forEach { save("folder~$it", card.find(it)!!.content!!.readBytes()) }
        card.childrenOf(card.find("wallet-backup-photos")!!.id).forEach { save("photos~${it.name}", it.content!!.readBytes()) }
        File(out, "old~file_actual.png").outputStream().use { stream ->
            BackupArchive(PhotoFilesImpl(phone.photoStore)).write(phone.repository.createBackup().getOrThrow(), stream)
        }
    }
}
