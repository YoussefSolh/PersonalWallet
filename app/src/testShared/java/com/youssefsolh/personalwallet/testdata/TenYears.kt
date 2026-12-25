package com.youssefsolh.personalwallet.testdata

import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Random
import java.util.TimeZone
import java.util.UUID

/**
 * What someone has in the app who has used it for ten years: 20,000 entries, about five a day, in 8
 * wallets and 3 currencies, 60 categories of their own, 15 budgets, 20 recurring transactions, 40 debts
 * and 300 photos (without their files).
 *
 * It holds together like real data: every balance is what its history adds up to, transfers and debts
 * have both their sides, and what is recurring has booked its entries. The last entry is from the day of
 * [now]. The same values always give the same data, id for id.
 */
class TenYears(val now: Long, private val zone: TimeZone = TimeZone.getDefault(), private val entries: Int = ENTRIES) {

    // Its numbers are laid down for good, those of kotlin.random are not
    private val random = Random(20_260_101)
    private val start = now - YEARS * 365 * DAY

    val currencies = listOf(
        currency("USD", "US Dollar", "$", rate = "1", isDefault = true),
        currency("EUR", "Euro", "€", rate = "0.9215"),
        currency("JPY", "Japanese Yen", "¥", rate = "154.32", decimals = 0)
    )
    private val byCode = currencies.associateBy { it.code }

    private val planned = listOf(
        // The share of the everyday entries that each has. The last ones are savings goals
        PlannedWallet("Everyday account", "USD", balance = "3482.17", share = 46),
        PlannedWallet("Credit card", "USD", balance = "-612.40", share = 30),
        PlannedWallet("Cash", "USD", balance = "86.50", share = 14),
        PlannedWallet("Joint account", "USD", balance = "1904.03", share = 6),
        PlannedWallet("Euro account", "EUR", balance = "745.88", share = 3),
        PlannedWallet("Travel cash", "JPY", balance = "12400", share = 1),
        PlannedWallet("🏖️ Holiday", "EUR", balance = "1450.00", goal = "2400.00", goalDays = 210, sinceDay = 3_300),
        PlannedWallet("🚗 New car", "USD", balance = "8200.00", goal = "15000.00", goalDays = 700, sinceDay = 2_900)
    )
    private val account = planned[0].id
    private val card = planned[1].id
    private val cash = planned[2].id
    private val goals = planned.takeLast(2).map { it.id }

    val categories: List<Category> = OWN_CATEGORIES.flatMap { (main, icon, parts) ->
        val type = if (main in OWN_INCOME) TransactionType.INCOME else TransactionType.EXPENSE
        val parent = category(main, icon, type, parentId = null)
        listOf(parent) + parts.map { category(it, icon, type, parent.id) }
    }
    private val expenseCategories = DefaultCategories.common.filter { it.startsWith("expense") } +
        categories.filter { it.type == TransactionType.EXPENSE }.map { it.id }
    private val incomeCategories = DefaultCategories.common.filter { it.startsWith("income") } +
        categories.filter { it.type == TransactionType.INCOME }.map { it.id }

    /** All of them up to date: nothing is due before tomorrow but two bills that ask first. */
    val recurring: List<RecurringTransaction> = RULES.mapIndexed { index, rule ->
        // Those of the last years have not all been there from the beginning
        val first = start + (rule.sinceDay + index % 28) * DAY
        val toCome = generateSequence(0) { it + 1 }.first { LocalDays.number(dateOf(first, rule.frequency, it), zone) > LocalDays.number(now, zone) }
        RecurringTransaction(
            id = id(),
            amount = BigDecimal(rule.amount),
            type = rule.type,
            description = rule.description,
            categoryId = rule.categoryId,
            fromWalletId = if (rule.type == TransactionType.INCOME) null else account,
            toWalletId = when (rule.type) {
                TransactionType.INCOME -> account
                TransactionType.TRANSFER -> goals[index % goals.size]
                TransactionType.EXPENSE -> null
            },
            frequency = rule.frequency,
            startDate = first,
            nextIndex = if (rule.isWaiting) toCome - 1 else toCome,
            isPaused = rule.isPaused,
            createdAt = first,
            updatedAt = first,
            asksFirst = rule.isWaiting
        )
    }

    private val booked = recurring.flatMap { rule ->
        (0 until rule.nextIndex).map { index ->
            val date = dateOf(rule.startDate, rule.frequency, index)
            entry(rule.type, rule.amount, rule.description, rule.categoryId, rule.fromWalletId, rule.toWalletId, date)
        }
    }

    private val debtEntries = mutableListOf<Transaction>()
    val debtPayments = mutableListOf<DebtPayment>()
    val debts: List<PersonDebt> = (0 until DEBTS).map(::debt)

    private val transfers = (0 until YEARS * 12 * 3).map { number ->
        val time = start + (number * DAYS / (YEARS * 12 * 3) * DAY) + timeOfDay()
        val (from, to) = listOf(account to cash, account to card, cash to planned[5].id, account to planned[4].id)[number % 4]
        entry(TransactionType.TRANSFER, amount(40, 400, from), "", SystemCategories.TRANSFER, from, to, time)
    }

    private val corrections = (0 until YEARS * 4).map { number ->
        val time = start + (number * DAYS / (YEARS * 4) + 3) * DAY + timeOfDay()
        entry(TransactionType.EXPENSE, amount(1, 20, cash), "", SystemCategories.ADJUSTMENT_EXPENSE, cash, null, time)
    }

    private val everyday = (entries - booked.size - debtEntries.size - transfers.size - corrections.size).let { count ->
        require(count > 0) { "Fewer entries than the recurring transactions and debts alone have" }
        (0 until count).map { number ->
            val entry = everyday(start + number.toLong() * DAYS / count * DAY + timeOfDay())
            if (number % 25 == 0 && entry.type == TransactionType.EXPENSE) entry.inTwoCategories() else entry
        }
    }

    /** Every now and then a receipt has a present on it. */
    private fun Transaction.inTwoCategories(): Transaction {
        val first = amount.multiply(BigDecimal("0.7")).setScale(amount.scale(), RoundingMode.HALF_UP)
        if (first.signum() == 0 || first.compareTo(amount) == 0) return this
        return copy(parts = listOf(TransactionPart(categoryId, first), TransactionPart("expense_gifts", amount - first, "Present")))
    }

    /** All of them, the oldest first. */
    val transactions: List<Transaction> =
        (booked + debtEntries + transfers + corrections + everyday)
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
            // The first year came from another app
            .map { if (it.timestamp < start + 365 * DAY) it.copy(importId = IMPORT) else it }

    val wallets: List<Wallet> = transactions.changesByWallet().let { changes ->
        planned.mapIndexed { index, wallet ->
            val balance = BigDecimal(wallet.balance)
            Wallet(
                id = wallet.id,
                name = wallet.name,
                balance = balance,
                currency = wallet.currency,
                currencySymbol = byCode.getValue(wallet.currency).symbol,
                // The list of wallets is in this order
                createdAt = start + wallet.sinceDay * DAY + index,
                updatedAt = now - DAY,
                openingBalance = balance - (changes[wallet.id] ?: BigDecimal.ZERO),
                currencyDecimals = byCode.getValue(wallet.currency).decimals,
                kind = if (wallet.goal == null) WalletKind.NORMAL else WalletKind.SAVINGS,
                goalAmount = wallet.goal?.let(::BigDecimal),
                goalDate = wallet.goalDays?.let { now + it * DAY }
            )
        }
    }

    /** One for everything, some for a week or two, and four that have carried over what was left for three years. */
    val budgets: List<Budget> = (0 until BUDGETS).map { number ->
        Budget(
            id = id(),
            categoryId = if (number == 0) Budget.ALL_SPENDING else expenseCategories[number * 3],
            amount = BigDecimal(if (number == 0) 4000 else 80 + 40 * number),
            currency = "USD",
            createdAt = start,
            updatedAt = now - (if (number in 1..4) 3 * 365 else 40) * DAY,
            period = when (number) {
                5, 6 -> BudgetPeriod.WEEK
                7, 8 -> BudgetPeriod.TWO_WEEKS
                else -> BudgetPeriod.MONTH
            },
            startDate = if (number in 7..8) now - 400 * DAY else null,
            carriesOver = number in 1..4
        )
    }

    /** On entries of the last three years, some of which have several, and on a few debts. */
    val photos: List<Attachment> = run {
        val latest = everyday.filter { it.timestamp > now - 3 * 365 * DAY }
        (0 until PHOTOS).map { number ->
            val record = if (number % 30 == 0) debts[number / 30].id else latest[number / 2 * latest.size / PHOTOS].id
            Attachment(
                id = id(), recordId = record, fileName = hex(32) + ".photo", fileKey = hex(43) + "=", checksum = hex(64),
                size = 300_000L + random.nextInt(400_000), createdAt = now - (PHOTOS - number) * DAY
            )
        }
    }

    fun toBackup() = BackupData(
        wallets = wallets, transactions = transactions, categories = categories, currencies = currencies, budgets = budgets,
        recurring = recurring, personDebts = debts, debtPayments = debtPayments, attachments = photos, timestamp = now
    )

    private fun everyday(time: Long): Transaction {
        val isIncome = random.nextInt(40) == 0
        val wallet = walletByShare()
        if (isIncome) {
            return entry(
                TransactionType.INCOME, amount(10, 900, wallet), sometimes(INCOME_TEXTS), oftenTheFirst(incomeCategories), null, wallet, time
            )
        }
        val category = oftenTheFirst(expenseCategories)
        // People write the same few things again and again, and now and then something new
        val text = when (random.nextInt(10)) {
            in 0..2 -> ""
            in 3..7 -> "${oftenTheFirst(PLACES)}${oftenTheFirst(THINGS)}"
            8 -> oftenTheFirst(OTHER_SCRIPTS)
            else -> "${oftenTheFirst(PLACES)}${oftenTheFirst(THINGS)}, no. ${random.nextInt(5_000)}"
        }
        return entry(TransactionType.EXPENSE, amount(2, 120, wallet), text, category, wallet, null, time)
    }

    private fun debt(number: Int): PersonDebt {
        val isLent = number % 3 != 0
        val date = start + (number + 1L) * DAYS / (DEBTS + 1) * DAY + timeOfDay()
        val amount = BigDecimal(50 + 10 * random.nextInt(60)).setScale(2)
        val given = debtEntry(date, amount, if (isLent) SystemCategories.DEBT_LENT else SystemCategories.DEBT_BORROWED, isLent)
        val debt = PersonDebt(
            id = id(), person = PEOPLE[number % PEOPLE.size], direction = if (isLent) DebtDirection.LENT else DebtDirection.BORROWED,
            amount = amount, currency = "USD", description = sometimes(DEBT_TEXTS), date = date,
            dueDate = if (number % 2 == 0) date + 90 * DAY else null, transactionId = given.id, createdAt = date, updatedAt = date
        )
        // The older ones are paid back, the last ten only in part
        val isOpen = number >= DEBTS - 10
        repeat(if (isOpen) 1 else 2) { index ->
            val payment = amount.divide(BigDecimal(2), 2, RoundingMode.UNNECESSARY)
            val paid = minOf(date + (index + 1) * 20 * DAY, now - 1)
            val back = debtEntry(
                paid, payment, if (isLent) SystemCategories.DEBT_REPAID_TO_ME else SystemCategories.DEBT_REPAID_BY_ME, isOut = !isLent
            )
            debtPayments += DebtPayment(id(), debt.id, payment, paid, back.id, createdAt = paid)
        }
        return debt
    }

    private fun debtEntry(time: Long, amount: BigDecimal, category: String, isOut: Boolean): Transaction = entry(
        if (isOut) TransactionType.EXPENSE else TransactionType.INCOME, amount, "", category,
        account.takeIf { isOut }, account.takeUnless { isOut }, time
    ).also { debtEntries += it }

    /** An entry with everything the app fills in by itself. */
    private fun entry(
        type: TransactionType, amount: BigDecimal, text: String, category: String, from: String?, to: String?, time: Long
    ): Transaction {
        val currency = currencyOf(from ?: to!!)
        val writtenAt = minOf(time + random.nextInt(3_600_000), now)
        return Transaction(
            id = id(), amount = amount, type = type, description = text, categoryId = category, fromWalletId = from, toWalletId = to,
            timestamp = minOf(time, now), createdAt = writtenAt, updatedAt = writtenAt,
            originalCurrency = currency.code, defaultCurrency = "USD",
            amountInDefaultCurrency = currency.convert(amount, byCode.getValue("USD"))!!, exchangeRate = currency.exchangeRateToDefault,
            destinationAmount = if (type == TransactionType.TRANSFER) currency.convert(amount, currencyOf(to!!)) else null
        )
    }

    private fun currencyOf(walletId: String): Currency = byCode.getValue(planned.first { it.id == walletId }.currency)

    /** Between these numbers of dollars, in the currency of the wallet and with its decimals. */
    private fun amount(least: Int, most: Int, walletId: String): BigDecimal {
        val cents = BigDecimal.valueOf(least * 100L + random.nextInt((most - least) * 100), 2)
        return byCode.getValue("USD").convert(cents, currencyOf(walletId))!!
    }

    private fun walletByShare(): String {
        var rest = random.nextInt(planned.sumOf { it.share })
        return planned.first { wallet -> (rest < wallet.share).also { rest -= wallet.share } }.id
    }

    /** The first ones much more often than the last ones, as it is with shops, categories and habits. */
    private fun <T> oftenTheFirst(items: List<T>): T = items[(items.size * random.nextDouble() * random.nextDouble() * random.nextDouble()).toInt()]

    private fun sometimes(texts: List<String>): String = if (random.nextBoolean()) texts[random.nextInt(texts.size)] else ""

    /** Between seven in the morning and eleven at night, UTC. */
    private fun timeOfDay(): Long = 7 * HOUR + random.nextInt((16 * HOUR).toInt())

    private fun id(): String = UUID(random.nextLong(), random.nextLong()).toString()
    private fun hex(length: Int): String = buildString { repeat(length) { append("0123456789abcdef"[random.nextInt(16)]) } }

    private fun dateOf(first: Long, frequency: RecurrenceFrequency, index: Int) = Recurrence.date(first, frequency, index, zone)

    private fun currency(code: String, name: String, symbol: String, rate: String, isDefault: Boolean = false, decimals: Int = 2) = Currency(
        code = code, name = name, symbol = symbol, exchangeRateToDefault = BigDecimal(rate), isDefault = isDefault, isManualRate = !isDefault,
        createdAt = start, updatedAt = start, decimals = decimals
    )

    private fun category(name: String, icon: String, type: TransactionType, parentId: String?) = Category(
        id = id(), name = name, icon = icon, color = "#009688", type = type, isCustom = true, createdAt = start, updatedAt = start, parentId = parentId
    )

    private inner class PlannedWallet(
        val name: String, val currency: String, val balance: String, val share: Int = 0,
        val goal: String? = null, val goalDays: Int? = null, val sinceDay: Int = 0
    ) {
        val id = id()
    }

    private class Rule(
        val description: String, val categoryId: String, val amount: String, val type: TransactionType = TransactionType.EXPENSE,
        val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY, val sinceDay: Int = 0,
        val isPaused: Boolean = false, val isWaiting: Boolean = false
    )

    companion object {
        const val ENTRIES = 20_000
        const val BUDGETS = 15
        const val DEBTS = 40
        const val PHOTOS = 300

        /** What the entries of the first year have as their import. */
        const val IMPORT = "import-of-the-first-year"

        /** Written on an entry again and again, by someone who searches for it. */
        const val OFTEN = "Corner shop"

        private const val YEARS = 10
        private const val HOUR = 60L * 60 * 1000
        private const val DAY = 24 * HOUR
        private const val DAYS = YEARS * 365L

        private val OWN_INCOME = setOf("Side jobs", "Children's money")
        private val OWN_CATEGORIES = listOf(
            Triple("Eating", "🥘", listOf("Market", "Bakery", "Canteen", "Takeaway")),
            Triple("House", "🏡", listOf("Repairs", "Tools", "Cleaning", "Balcony")),
            Triple("Car", "🚙", listOf("Petrol", "Workshop", "Car wash", "Motorway")),
            Triple("Children", "🧸", listOf("School", "Swimming", "Toys", "Pocket money")),
            Triple("Health", "💊", listOf("Pharmacy", "Dentist", "Glasses", "Physiotherapy")),
            Triple("Holidays", "🏝️", listOf("Flights", "Hotels", "Museums", "Souvenirs")),
            Triple("Hobbies", "🎸", listOf("Guitar", "Climbing", "Photography", "Board games")),
            Triple("Garden", "🌱", listOf("Plants", "Soil", "Seeds", "Fence")),
            Triple("Pets", "🐈", listOf("Cat food", "Vet", "Cat litter", "Cat sitter")),
            Triple("Office", "🖇️", listOf("Paper", "Software", "Postage", "Printer")),
            Triple("Side jobs", "🧰", listOf("Lessons", "Translations", "Flea market", "Repairs for others")),
            Triple("Children's money", "👪", listOf("Benefit", "Tax credit", "Grandparents", "Refunds from school"))
        )

        private val RULES = listOf(
            Rule("Salary", "income_salary", "4200.00", TransactionType.INCOME),
            Rule("Rent", "expense_rent", "1450.00"),
            Rule("Electricity", "expense_utilities", "82.00"),
            Rule("Internet", "expense_internet", "39.90"),
            Rule("Phone", "expense_internet", "24.99", sinceDay = 700),
            Rule("Insurance", "expense_insurance", "61.20"),
            Rule("Gym", "expense_fitness", "35.00", sinceDay = 1_200, isPaused = true),
            Rule("Films", "expense_subscriptions", "12.99", sinceDay = 900),
            Rule("Music", "expense_subscriptions", "9.99", sinceDay = 1_500),
            Rule("Newspaper", "expense_books", "18.00", sinceDay = 1_900),
            Rule("Swimming lessons", "expense_children", "48.00", sinceDay = 2_400),
            Rule("Donation", "expense_charity", "15.00", sinceDay = 1_000),
            Rule("Cleaner", "expense_laundry", "60.00", frequency = RecurrenceFrequency.EVERY_TWO_WEEKS, sinceDay = 2_600),
            Rule("Market day", "expense_groceries", "35.00", frequency = RecurrenceFrequency.WEEKLY, sinceDay = 3_000),
            Rule("Car tax", "expense_taxes", "212.00", frequency = RecurrenceFrequency.YEARLY),
            Rule("Tax adviser", "expense_taxes", "320.00", frequency = RecurrenceFrequency.YEARLY, sinceDay = 1_460),
            Rule("For the holiday", SystemCategories.TRANSFER, "120.00", TransactionType.TRANSFER, sinceDay = 3_300),
            Rule("For the car", SystemCategories.TRANSFER, "200.00", TransactionType.TRANSFER, sinceDay = 2_900),
            Rule("Water bill", "expense_utilities", "44.00", sinceDay = 2_000, isWaiting = true),
            Rule("Credit card bill", "expense_bills", "75.00", sinceDay = 2_200, isWaiting = true)
        )

        private val PLACES = listOf(
            OFTEN, "Supermarket", "Weekly shop", "Bakery", "Café Central", "Lunch", "Petrol station", "Pharmacy", "Station kiosk",
            "Book shop", "Cinema", "Hardware store", "Market hall", "Pizza", "Bus", "Taxi", "Haircut", "Garden centre", "Shoe shop",
            "Canteen", "Ice cream", "Museum", "Zoo", "Toy shop", "Flower shop", "Dentist", "Car park", "Post office", "Bike shop", "Kebab"
        )
        private val THINGS = listOf(
            "", " with Sam", " at the station", " on the way home", " for the weekend", " for Lena", " with the children", " in town",
            " before work", " with colleagues", ", bread and milk", ", present for Noor", ", new season", ", second visit", " with Omar",
            " after school", ", shared", " for the party", ", too expensive", ", offer", " at the airport", " near the office", ", last minute",
            " with Grandma", " for the office", ", refund expected", " in the evening", ", quick stop", " on holiday", " for the garden"
        )
        private val OTHER_SCRIPTS = listOf("Кофе с собой", "مخبز الحي", "Crème brûlée", "Продукты", "قهوة", "Müller", "चाय", "Año nuevo", "咖啡")
        private val INCOME_TEXTS = listOf("Refund", "Sold on the flea market", "Birthday", "Overtime", "Lesson", "Deposit back")
        private val DEBT_TEXTS = listOf("Concert tickets", "Dinner", "Holiday flat", "Bicycle", "Moving")
        private val PEOPLE = listOf("Sam", "Lena", "Omar", "Noor", "Grandma", "Maria", "Chen", "Ivan", "Priya", "Lucas")
    }
}
