package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/** Files made by somebody else, or damaged: read safely, or refused with nothing worse than a message. */
class BackupLimitsTest {

    /** One record of every kind, with everything filled in that can be left empty. */
    private val full = BackupData(
        wallets = listOf(
            Wallet(
                id = "w", name = "Pocket", balance = BigDecimal("10.00"), createdAt = 1, updatedAt = 2,
                openingBalance = BigDecimal("3.00"), kind = WalletKind.SAVINGS, goalAmount = BigDecimal("900.00"), goalDate = 3, checkedUntil = 4
            )
        ),
        transactions = listOf(
            Transaction(
                id = "t", amount = BigDecimal("5.00"), type = TransactionType.TRANSFER, description = "Lunch", categoryId = "c",
                fromWalletId = "w", toWalletId = "x", relatedTransactionId = "u", timestamp = 1, createdAt = 2, updatedAt = 3,
                amountInDefaultCurrency = BigDecimal("5.10"), exchangeRate = BigDecimal("0.98"), destinationAmount = BigDecimal("4.90"),
                importId = "i", sharedTotal = BigDecimal("20.00")
            )
        ),
        categories = listOf(
            Category("c", "Food", "F", "#FF0000", TransactionType.EXPENSE, createdAt = 1, updatedAt = 2, parentId = "m")
        ),
        currencies = listOf(
            Currency("EUR", "Euro", "€", BigDecimal("0.92"), createdAt = 1, updatedAt = 2, lastRateUpdate = 3)
        ),
        budgets = listOf(
            Budget("b", "c", BigDecimal("300.00"), "EUR", createdAt = 1, updatedAt = 2, period = BudgetPeriod.WEEK, startDate = 3)
        ),
        recurring = listOf(
            RecurringTransaction(
                id = "r", amount = BigDecimal("7.00"), type = TransactionType.EXPENSE, description = "Bus", categoryId = "c",
                fromWalletId = "w", toWalletId = "x", frequency = RecurrenceFrequency.DAILY, startDate = 1, nextIndex = 4,
                createdAt = 2, updatedAt = 3, endDate = 5, isSubscription = true, trialEndsOn = 6, previousAmount = BigDecimal("6.00"), amountChangedOn = 7
            )
        ),
        personDebts = listOf(
            PersonDebt(
                id = "d", person = "Sam", direction = DebtDirection.LENT, amount = BigDecimal("20.00"), currency = "EUR",
                description = "Concert", date = 1, dueDate = 2, transactionId = "t", createdAt = 3, updatedAt = 4, expenseId = "t"
            )
        ),
        debtPayments = listOf(DebtPayment("p", "d", BigDecimal("8.00"), date = 1, transactionId = "t", createdAt = 2)),
        circles = listOf(
            SavingsCircle(
                "o", "Family", "EUR", BigDecimal("50.00"), RecurrenceFrequency.MONTHLY, startDay = 1, rounds = 4, isOrganiser = true, walletId = "w",
                note = "Cash", closedDay = 2, settledDay = 3, createdAt = 4, updatedAt = 5
            )
        ),
        circleMembers = listOf(CircleMember("m", "o", "Kim", isMe = true, place = 2, isHalf = true, createdAt = 1)),
        circlePayments = listOf(
            CirclePayment(
                "q", "o", "m", round = 1, direction = CirclePaymentDirection.PAID_IN, amount = BigDecimal("25.00"), day = 1, transactionId = "t",
                method = CirclePaymentMethod.CASH, createdAt = 2
            )
        ),
        loans = listOf(
            Loan(
                "l", "Car", "Bank", "EUR", "Blue", borrowed = BigDecimal("9000.00"), owedAtStart = BigDecimal("8000.00"), startedOn = 1, firstDueDay = 2,
                kind = LoanKind.EQUAL_PAYMENTS, ratePerYear = BigDecimal("4.50"), payment = BigDecimal("300.00"), numberOfPayments = 30, walletId = "w",
                recurringId = "r", receivedTransactionId = "t", createdAt = 3, updatedAt = 4
            )
        ),
        loanPayments = listOf(
            LoanPayment(
                "n", "l", day = 1, dueDay = 2, principal = BigDecimal("270.00"), interest = BigDecimal("30.00"), extra = BigDecimal("5.00"),
                transactionId = "t", interestTransactionId = "t", createdAt = 3
            )
        ),
        belongings = listOf(Belonging("g", "Ring", BelongingKind.GOLD, "EUR", "Old", BigDecimal("7.50"), "g", createdAt = 1, updatedAt = 2)),
        belongingValues = listOf(BelongingValue("v", "g", day = 1, value = BigDecimal("400.00"), createdAt = 2)),
        attachments = listOf(Attachment("a", "t", "photo.enc", "key", "sum", size = 7, createdAt = 1)),
        timestamp = 1
    )

    private fun assertRefused(text: String, message: String = text.take(200)) {
        val error = assertThrows(message, DomainException::class.java) { BackupFormat.decodeFile(text) }
        assertWithMessage(message).that(error.error).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    private fun walletWith(balance: String) =
        """{"wallets":[{"id":"w1","name":"Cash","balance":"$balance","currency":"USD"}],"transactions":[],"categories":[],"version":"3"}"""

    // ---- Numbers

    @Test
    fun `a small file with an enormous balance is not a backup`() {
        assertThat(BackupFormat.decodeFile(walletWith("250.00")).wallets.single().balance).isEqualTo(BigDecimal("250.00"))
        for (balance in listOf("1E+20000000", "1E+300000", "1E-999999999", "9".repeat(5_000), "NaN", "")) {
            assertRefused(walletWith(balance))
        }
    }

    @Test(timeout = 10_000)
    fun `a number of a million digits is refused before it is worked out`() {
        assertRefused(walletWith("3".repeat(1_000_000)))
    }

    // ---- Every field

    /**
     * Goes through the whole file and puts something absurd into one field after the other.
     * A new field that has no limit yet makes this fail: give it one in BackupLimits.kt.
     */
    @Test
    fun `no field takes an absurd number, date or text`() {
        val file = Json.parseToJsonElement(BackupFormat.encode(full))
        var tried = 0
        file.forEachField { path, value ->
            val absurd = when {
                path == "/version" || value is JsonNull || value.booleanOrNull != null -> emptyList()
                // How large a photo may be is up to the code that opens its file
                path.endsWith("/size") -> emptyList()
                value.isString && value.content.toBigDecimalOrNull() != null -> listOf("1E+20000000", "1E-20000000", "7".repeat(100_000))
                value.isString -> emptyList()
                // The years 128,725 and -124,786
                else -> listOf(4_000_000_000_000_000, -4_000_000_000_000_000)
            }
            for (replacement in absurd) {
                assertRefused(file.with(path, replacement).toString(), "$path = ${replacement.toString().take(30)}")
                tried++
            }
            if (value.isString) {
                val outcome = runCatching { BackupFormat.decode(file.with(path, "x".repeat(100_000)).toString()) }
                outcome.exceptionOrNull()?.let { assertThat(it).isInstanceOf(DomainException::class.java) }
                outcome.getOrNull()?.let { assertWithMessage(path).that(longestText(it)).isAtMost(Limits.DESCRIPTION_LENGTH) }
                tried++
            }
        }
        // Every kind of record was there to be tried
        assertThat(tried).isAtLeast(150)
    }

    private fun longestText(backup: BackupData): Int {
        var longest = 0
        Json.parseToJsonElement(BackupFormat.encode(backup)).forEachField { _, value -> longest = maxOf(longest, value.content.length) }
        return longest
    }

    private fun JsonElement.forEachField(path: String = "", action: (String, JsonPrimitive) -> Unit) {
        when (this) {
            is JsonObject -> forEach { (name, value) -> value.forEachField("$path/$name", action) }
            is JsonArray -> forEachIndexed { index, value -> value.forEachField("$path/$index", action) }
            is JsonPrimitive -> action(path, this)
        }
    }

    private fun JsonElement.with(path: String, replacement: Any): JsonElement {
        if (path.isEmpty()) return if (replacement is Number) JsonPrimitive(replacement) else JsonPrimitive(replacement.toString())
        val name = path.drop(1).substringBefore('/')
        val rest = path.drop(1 + name.length)
        return when (this) {
            is JsonObject -> JsonObject(mapValues { (key, value) -> if (key == name) value.with(rest, replacement) else value })
            is JsonArray -> JsonArray(mapIndexed { index, value -> if (index == name.toInt()) value.with(rest, replacement) else value })
            is JsonPrimitive -> error("Nothing at $path")
        }
    }

    // ---- Dates and counters

    private fun ruleWith(startDate: Long, nextIndex: Int) =
        full.copy(recurring = listOf(full.recurring.single().copy(startDate = startDate, nextIndex = nextIndex)))

    private val json = Json { encodeDefaults = true }

    /** Past the check that stops the app from writing such a file itself. */
    private fun textOf(backup: BackupData) =
        json.encodeToString(BackupData.serializer(), backup)

    @Test
    fun `dates from 1900 to 2200 are taken, wherever on earth they were entered`() {
        val firstOf1900 = -2_208_988_800_000L
        val endOf2200 = 7_289_654_400_000L - 1
        val hours14 = 14L * 60 * 60 * 1000
        for (date in listOf(firstOf1900 - hours14, firstOf1900, 0L, endOf2200, endOf2200 + hours14)) {
            assertThat(BackupFormat.decode(textOf(ruleWith(date, 0))).recurring.single().startDate).isEqualTo(date)
        }
        val year = 366L * 24 * 60 * 60 * 1000
        assertRefused(textOf(ruleWith(firstOf1900 - year, 0)))
        assertRefused(textOf(ruleWith(endOf2200 + year, 0)))
    }

    @Test
    fun `a counter below zero or beyond all dates is refused`() {
        assertThat(BackupFormat.decode(textOf(ruleWith(0, 20_000))).recurring.single().nextIndex).isEqualTo(20_000)
        assertRefused(textOf(ruleWith(0, -1)))
        assertRefused(textOf(ruleWith(0, Int.MIN_VALUE)))
        // Fourteen times this is more than an Int holds
        assertRefused(textOf(ruleWith(0, 200_000_000)))
    }

    @Test
    fun `a currency has a few decimals, not thousands`() {
        fun withDecimals(decimals: Int) = textOf(
            full.copy(
                currencies = listOf(full.currencies.single().copy(decimals = decimals)),
                wallets = listOf(full.wallets.single().copy(currencyDecimals = decimals))
            )
        )
        for (decimals in listOf(0, 2, 3, 8)) {
            assertThat(BackupFormat.decode(withDecimals(decimals)).currencies.single().decimals).isEqualTo(decimals)
        }
        for (decimals in listOf(-1, 9, 1_000_000_000, Int.MIN_VALUE)) assertRefused(withDecimals(decimals))
        assertRefused(textOf(full.copy(wallets = listOf(full.wallets.single().copy(currencyDecimals = 50)))))
    }

    @Test
    fun `a debt of nothing is refused, because no part of it can be paid`() {
        val zero = BigDecimal("0.00")
        assertRefused(textOf(full.copy(personDebts = listOf(full.personDebts.single().copy(amount = zero)))))
        assertRefused(textOf(full.copy(debtPayments = listOf(full.debtPayments.single().copy(amount = zero)))))
    }

    @Test
    fun `amounts that no plan can be made with are refused`() {
        val (zero, less) = BigDecimal("0.00") to BigDecimal("-0.01")
        assertRefused(textOf(full.copy(circles = listOf(full.circles.single().copy(contribution = zero)))))
        assertRefused(textOf(full.copy(circlePayments = listOf(full.circlePayments.single().copy(amount = less)))))
        assertRefused(textOf(full.copy(loans = listOf(full.loans.single().copy(owedAtStart = less)))))
        assertRefused(textOf(full.copy(loans = listOf(full.loans.single().copy(payment = less)))))
        assertRefused(textOf(full.copy(belongingValues = listOf(full.belongingValues.single().copy(value = less)))))
        // What was sold is worth nothing, and a correction can go either way
        BackupFormat.decode(textOf(full.copy(belongingValues = listOf(full.belongingValues.single().copy(value = zero)))))
        BackupFormat.decode(textOf(full.copy(loanPayments = listOf(full.loanPayments.single().copy(principal = less, isCorrection = true)))))
    }

    // ---- Texts

    @Test
    fun `texts that are too long are cut, and nothing else about the record changes`() {
        val long = "Très long 💰 ".repeat(1_000)
        val wallet = full.wallets.single().copy(name = long, currencySymbol = long)
        val transaction = full.transactions.single().copy(description = long)
        val category = full.categories.single().copy(name = long, icon = "👩‍👩‍👧‍👦")
        val currency = full.currencies.single().copy(name = long, symbol = long)
        val debt = full.personDebts.single().copy(person = long, description = long)
        val read = BackupFormat.decode(
            textOf(
                full.copy(
                    wallets = listOf(wallet), transactions = listOf(transaction), categories = listOf(category),
                    currencies = listOf(currency), personDebts = listOf(debt)
                )
            )
        )

        val name = long.cutTo(200)
        assertThat(read.wallets.single()).isEqualTo(wallet.copy(name = name, currencySymbol = long.cutTo(20)))
        assertThat(read.transactions.single()).isEqualTo(transaction.copy(description = long.cutTo(5_000)))
        assertThat(read.categories.single()).isEqualTo(category.copy(name = name))
        assertThat(read.currencies.single()).isEqualTo(currency.copy(name = name, symbol = long.cutTo(20)))
        assertThat(read.personDebts.single()).isEqualTo(debt.copy(person = name, description = long.cutTo(5_000)))
    }

    @Test
    fun `ordinary texts are left alone, brackets included`() {
        val note = "Rent (March) [paid] {cash} \"deposit\" \\ ".repeat(30) + "[".repeat(100)
        val backup = full.copy(transactions = listOf(full.transactions.single().copy(description = note)))
        assertThat(BackupFormat.decode(BackupFormat.encode(backup))).isEqualTo(backup)
    }

    // ---- The file as a whole

    @Test(timeout = 10_000)
    fun `deeply nested text is refused before it is read, whatever its size`() {
        assertRefused("[".repeat(30))
        assertRefused("[".repeat(200_000))
        assertRefused("""{"wallets":""".repeat(100_000))
        // In a place where the reader would skip it
        assertRefused(walletWith("1").replace("\"version\"", "\"later\":${"[".repeat(30)}${"]".repeat(30)},\"version\""))
        assertRefused("""{"version":${"[".repeat(100_000)}""")
    }

    @Test
    fun `more wallets than anyone has are refused, many transactions are not`() {
        val wallets = List(10_001) { Wallet(id = "w$it", name = "", balance = BigDecimal.ZERO, createdAt = 1, updatedAt = 1) }
        assertRefused(textOf(full.copy(wallets = wallets)), "10,001 wallets")
        assertThat(BackupFormat.decode(textOf(full.copy(wallets = wallets.drop(1)))).wallets).hasSize(10_000)

        // A few bills with friends every week come to that in some years, and then a backup must not fail
        val debts = List(12_000) { full.personDebts.single().copy(id = "d$it") }
        assertThat(BackupFormat.decode(BackupFormat.encode(full.copy(personDebts = debts))).personDebts).hasSize(12_000)

        val transactions = List(12_000) { full.transactions.single().copy(id = "t$it") }
        assertThat(BackupFormat.decode(textOf(full.copy(transactions = transactions))).transactions).hasSize(12_000)
    }

    @Test
    fun `a damaged file is read or refused, and nothing else happens`() {
        val text = BackupFormat.encode(full)
        val random = Random(7)
        val pieces = listOf("", "\"", "{", "}", "[", "]", ",", ":", "\\", "0", "-", "e9", "null", "\u0000", "\uD83D", "9".repeat(30))
        repeat(5_000) { round ->
            val start = random.nextInt(text.length)
            val end = minOf(text.length, start + random.nextInt(4))
            val damaged = if (round % 10 == 0) text.take(start) else text.take(start) + pieces.random(random) + text.drop(end)
            try {
                BackupFormat.decodeFile(damaged)
            } catch (e: DomainException) {
                assertThat(e.error).isAnyOf(DomainError.NOT_A_BACKUP_FILE, DomainError.BACKUP_FROM_NEWER_VERSION)
            }
        }
    }

    // ---- What the app writes itself

    @Test
    fun `the most the app stores can be read again`() {
        val most = BigDecimal("9".repeat(Limits.STORED_DIGITS) + "." + "9".repeat(Limits.STORED_DECIMALS))
        val least = BigDecimal("1E-${Limits.STORED_DECIMALS}")
        val backup = full.copy(
            wallets = listOf(
                full.wallets.single().copy(name = "n".repeat(Limits.NAME_LENGTH), balance = most.negate()),
                full.wallets.single().copy(id = "w2", balance = most)
            ),
            transactions = listOf(
                full.transactions.single().copy(
                    description = "d".repeat(Limits.DESCRIPTION_LENGTH),
                    amount = most, destinationAmount = most, amountInDefaultCurrency = most, exchangeRate = least
                )
            ),
            currencies = listOf(full.currencies.single().copy(exchangeRateToDefault = least, symbol = "s".repeat(Limits.SYMBOL_LENGTH)))
        )
        assertThat(BackupFormat.decode(BackupFormat.encode(backup))).isEqualTo(backup)
    }

    @Test
    fun `a backup that would be refused later is not written in the first place`() {
        val tooLarge = BigDecimal("1E+18")
        assertThrows(DomainException::class.java) {
            BackupFormat.encode(full.copy(wallets = listOf(full.wallets.single().copy(balance = tooLarge))))
        }
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.encode(ruleWith(startDate = Long.MAX_VALUE, nextIndex = 0)) }
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.encode(ruleWith(startDate = 0, nextIndex = -1)) }
    }
}
