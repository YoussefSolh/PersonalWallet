package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.first
// Files, and the phone itself

suspend fun Person.importFile() {
    val books = books()
    val known = books.everyday().map { it.text("name") to it.text("currency") }
    fun new() = next("Account") to books.coins.keys.toList().pick()!!
    val places = List(random.nextInt(1, 4)) { known.pick().takeUnless { oneIn(3) } ?: new() }.distinct()
    val categories = listOf("Food", "Salary", next("Hobby"))
    val lines = List(random.nextInt(1, 12)) {
        val (name, coin) = places.pick()!!
        val day = dayOf(clock.now).plusDays(random.nextInt(-90, 6).toLong())
        val amount = BigDecimal.valueOf(random.nextLong(1, 1_000_000), 2).let { if (oneIn(4)) it else it.negate() }
        "$day,$name,$amount,$coin,${categories.pick()},${anyText().replace("\"", "'").replace(",", ";")}"
    }
    val currencies = app.currencies.getAllCurrencies().first()
    val file = OpenedFile.open(
        ("Date,Wallet,Amount,Currency,Category,Description\n" + lines.joinToString("\n")).toByteArray(), null, currencies, clock.now,
        TimeZone.getDefault(), Locale.UK
    )
    val content = file.read(file.findReading())
    val planner = ImportPlanner(
        content, file.findReading(), app.importSurroundings(content), builtInNames = emptyMap(), fileName = "file.csv", now = clock.now,
        zone = TimeZone.getDefault(), locale = Locale.US
    )
    val choices = ImportChoices(
        wallets = places.filter { it in known }.associate { (name, coin) ->
            FileWallet(name, coin) to WalletChoice.Existing(books.everyday().first { it["name"] == name }.text("id"), keepsBalance = oneIn(2))
        },
        withFuture = oneIn(2)
    )
    val plan = planner.plan(choices)
    note("${plan.entries.size} of ${lines.size} lines for ${places.joinToString()}")
    if (!plan.isReady) return
    // The preview says what every balance will be
    val changes = plan.wallets.filter { it.wallet != null }.associate { it.wallet!!.id to it.balance!! - it.wallet!!.balance }
    val import = expect(changes = changes) { app.saveImport(plan, null) }!!
    val after = books()
    for (new in plan.wallets.filter { it.isNew }) {
        val sum = plan.entries.filter { it.wallet == new.file }
            .fold(BigDecimal.ZERO) { sum, entry -> if (entry.kind.name == "INCOME") sum + entry.amount else sum - entry.amount }
        val wallet = after.wallets.single { it["name"] == (new.choice as WalletChoice.Create).name && books.wallet(it["id"]) == null }
        assertWithMessage("Balance of a new wallet").that(wallet.number("balance")).isEquivalentAccordingToCompareTo(sum)
    }
    assertThat(after.entries.count { it["importId"] == import.id }).isEqualTo(plan.entries.size)
    /** A wallet starts again with what it had before the import, whatever has become of that since. */
    fun check(untilNow: Books, now: Books) {
        fun start(books: Books, id: String?) = books.wallet(id)?.number("openingBalance")
        for (wallet in books.wallets) {
            val start = start(untilNow, wallet["id"])
            if (start == null || start.compareTo(start(after, wallet["id"])) != 0) continue
            assertWithMessage("${wallet["name"]} starts with").that(start(now, wallet["id"]))
                .isEquivalentAccordingToCompareTo(wallet.number("openingBalance"))
        }
    }
    // With their wallet its entries go too, and for good after a month
    fun isGone(now: Books) = now.mine("transactions").none { it["importId"] == import.id }
    undoableImport = Undoable("the import", books, clock.now, check = ::check, isGone = ::isGone) { app.undoImport(import.id) }
}

/** Only what the database knows of a photo. It goes into backups and comes back with them. */
suspend fun Person.photo() {
    val record = pickOrMake({ books().entries + books().mine("person_debts") }) { write(TransactionType.EXPENSE) } ?: return
    val photo = Attachment(newId(), record.text("id"), next("photo"), "key", "sum", 7L, clock.now)
    app.database.attachmentDao().insert(photo.toEntity(app.owner.id()))
}

suspend fun Person.backUp() {
    val data = app.backups.createBackup().getOrThrow()
    val text = BackupFormat.encode(data)
    assertWithMessage("What is read from a file").that(BackupFormat.decode(text)).isEqualTo(data)
    note("${data.transactions.size} entries")
    made += MadeBackup(text, data.withoutIds())
}

suspend fun Person.restore() {
    val others = if (oneIn(4)) backupOfSomebodyElse(clock.now - 40 * DAY) else null
    val backup = others?.let { MadeBackup(BackupFormat.encode(it), it.withoutIds()) } ?: pickOrMake({ made }) { backUp() } ?: return
    val before = books()
    note((if (others != null) "of somebody else" else "backup ${made.indexOf(backup) + 1} of ${made.size}") + ", after ${restores.size} others")
    expect { app.backups.restoreBackup(BackupFormat.decode(backup.text)) }
    others?.let { requireRates(it.currencies, before) }
    val after = books()
    for (code in before.coins.keys) before.rate(code)?.let { assertWithMessage("$code counts as before").that(after.rate(code)).isEqualTo(it) }
    assertThat(app.backups.createBackup().getOrThrow().withoutIds()).containsExactlyElementsIn(backup.content).inOrder()
    // Not worth keeping: nothing but categories, for example
    if (before.wallets.isNotEmpty() || listOf("person_debts", "savings_circles", "loans", "belongings").any { before.living(it).isNotEmpty() }) {
        restores += Undoable("the restore", before, clock.now) { app.backups.undoRestore() }
    }
    undoable = null
    undoableImport = null
}

/** Rates that are here stay, and the ones that come with a backup keep their distance from each other. */
private suspend fun Person.requireRates(theirs: List<Currency>, before: Books) {
    val now = books()
    val shared = theirs.filter { it.hasRate && before.rate(it.code) != null }
    val base = shared.firstOrNull { before.coins.getValue(it.code).isSet("is_default") } ?: shared.firstOrNull()
    fun requireCounted(what: String, coin: Currency, rate: BigDecimal?, theirRate: BigDecimal, here: BigDecimal, there: BigDecimal) {
        val expected = (theirRate * here).divide(there, PRECISE)
        assertWithMessage("$what rate of ${coin.code}").that(((rate ?: BigDecimal.ZERO) - expected).abs()).isAtMost(expected.movePointLeft(8))
    }
    for (coin in theirs) {
        if (before.rate(coin.code) != null) {
            assertWithMessage("First rate of ${coin.code}").that(now.firstRate(coin.code)).isEqualTo(before.firstRate(coin.code))
        } else if (base == null) {
            assertWithMessage("Rate of ${coin.code}").that(now.rate(coin.code)).isNull()
        } else {
            requireCounted("Used", coin, now.rate(coin.code), coin.rateInUse, before.rate(base.code)!!, base.rateInUse)
            requireCounted("First", coin, now.firstRate(coin.code), coin.firstRate, before.firstRate(base.code)!!, base.firstRate)
        }
    }
}

suspend fun Person.timePasses() {
    val days = if (oneIn(5)) random.nextInt(60, 130) else random.nextInt(1, 12)
    note("$days days")
    clock.pass(days * DAY + random.nextLong(DAY))
    undoable = null
}

suspend fun Person.clockSetBack() {
    val days = random.nextInt(1, 400)
    note("$days days")
    clock.set(clock.now - days * DAY)
    undoable = null
}

suspend fun Person.travel() {
    val zone = ZONES.pick()!!
    note(zone)
    val books = books()
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    // How many instalments there are, and what each of them costs, is the same everywhere
    for (rule in books.mine("recurring_transactions").filter { it["instalmentTotal"] != null }) {
        val stored = app.recurring.getById(rule.text("id"))!!
        val number = books.datesInAll(rule)
        assertWithMessage("Instalments in $zone").that(stored.times).isEqualTo(number)
        for (index in 0 until number) {
            assertWithMessage("Instalment $index in $zone").that(stored.amountOf(index)).isEquivalentAccordingToCompareTo(books.amountOf(rule, index.toLong()))
        }
    }
}

suspend fun Person.monthStartsOn() {
    val day = random.nextInt(1, 32)
    note("$day")
    app.periodSettings.setMonthStartDay(day)
}

suspend fun Person.payDayIs() {
    val payDay = when (random.nextInt(4)) {
        0 -> PayDay.MonthStart
        1 -> PayDay.EveryWeeks(weeks = random.nextInt(1, 3), countedFrom = dayOf(clock.now).toEpochDay() + random.nextInt(-9, 9))
        2 -> PayDay.NextIncome
        else -> PayDay.DayOfMonth(random.nextInt(1, 32))
    }
    note("$payDay")
    app.payDaySettings.setPayDay(payDay)
}

private val ZONES = listOf(
    "UTC", "Asia/Beirut", "America/New_York", "America/Sao_Paulo", "Pacific/Kiritimati", "Pacific/Pago_Pago", "Asia/Kolkata", "Australia/Lord_Howe"
)
