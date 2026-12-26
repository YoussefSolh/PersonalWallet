package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.flow.first

/** Everything somebody can do with the app. The higher the number, the more often it happens. */
enum class Deed(val weight: Int, val run: suspend Person.() -> Unit) {
    SPEND(20, { write(TransactionType.EXPENSE) }),
    EARN(8, { write(TransactionType.INCOME) }),
    REPEAT(4, { repeatEntry() }),
    MOVE(12, { move() }),
    CHANGE_ENTRY(14, { changeEntry() }),
    DELETE_ENTRY(8, { deleteEntry() }),
    UNDO(12, { undo() }),
    SETTLE(4, { settle() }),
    LEND(4, { lend() }),
    PAY_BACK(6, { payBack() }),
    PAY_SEVERAL(4, { paySeveral() }),
    TAKE_PAYMENT_BACK(2, { deletePayment() }),
    LOOK_AT_THE_BANK(5, { lookAtTheBank() }),
    PUT_BACK(5, { putBack() }),
    DELETE_FOR_GOOD(2, { deleteForGood() }),
    RENAME(1, { rename() }),
    CHANGE_TAG(4, { changeTag() }),
    CHANGE_DEBT(1, { changeDebt() }),
    DELETE_DEBT(1, { deleteDebt() }),
    SHARE_BILL(3, { shareBill() }),
    DELETE_SHARED_BILL(2, { deleteSharedBill() }),
    CHANGE_SHARED_BILL(3, { changeSharedBill() }),
    BILL_OF_ANOTHER(2, { billOfAnother() }),
    NEW_CIRCLE(2, { newCircle() }),
    PAY_CIRCLE(4, { payCircle() }),
    CHANGE_CIRCLE(3, { changeCircle() }),
    DELETE_CIRCLE(1, { deleteCircle() }),
    NEW_LOAN(2, { newLoan() }),
    PAY_LOAN(4, { payLoan() }),
    CHANGE_LOAN(2, { changeLoan() }),
    DELETE_LOAN(1, { deleteLoan() }),
    NEW_BELONGING(2, { newBelonging() }),
    VALUE_BELONGING(2, { valueBelonging() }),
    CHANGE_SUBSCRIPTION(2, { changeSubscription() }),
    NEW_WALLET(4, { newWallet() }),
    CHANGE_WALLET(5, { changeWallet() }),
    DELETE_WALLET(2, { deleteWallet() }),
    CHANGE_CARD(4, { changeCard() }),
    BUY_IN_INSTALMENTS(4, { buyInInstalments() }),
    PAY_OFF(2, { payOffPurchase() }),
    PAY_CARD(4, { payCard() }),
    CHANGE_ACCOUNT(4, { changeAccount() }),
    NEW_DEBIT_CARD(3, { newDebitCard() }),
    CHANGE_DEBIT_CARD(2, { changeDebitCard() }),
    ENTER_INTEREST(4, { enterInterest() }),
    NEW_GOAL(3, { newGoal() }),
    CHANGE_GOAL(2, { changeGoal() }),
    PUT_ASIDE(5, { putAside() }),
    TAKE_OUT(3, { takeOut() }),
    CLOSE_GOAL(2, { closeGoal() }),
    OPEN_GOAL(1, { openGoal() }),
    NEW_RULE(4, { newRule() }),
    CHANGE_RULE(2, { changeRule() }),
    ANSWER_BILL(5, { answerBill() }),
    EVERY_DAY(10, { everyDay() }),
    SET_BUDGET(3, { setBudget() }),
    DELETE_BUDGET(1, { deleteBudget() }),
    NEW_CATEGORY(3, { newCategory() }),
    CHANGE_CATEGORY(2, { changeCategory() }),
    DELETE_CATEGORY(1, { deleteCategory() }),
    NEW_CURRENCY(3, { newCurrency() }),
    CHANGE_CURRENCY(4, { changeCurrency() }),
    DELETE_CURRENCY(1, { deleteCurrency() }),
    ANOTHER_DEFAULT(3, { anotherDefault() }),
    ONLINE_RATES(2, { onlineRates() }),
    IMPORT(3, { importFile() }),
    PHOTO(3, { photo() }),
    BACK_UP(4, { backUp() }),
    RESTORE(3, { restore() }),
    TIME_PASSES(8, { timePasses() }),
    CLOCK_SET_BACK(1, { clockSetBack() }),
    TRAVEL(2, { travel() }),
    MONTH_STARTS_ON(1, { monthStartsOn() }),
    PAY_DAY_IS(2, { payDayIs() })
}

/** What exactly is done follows from [seed] and from what there is at that moment. So any step can be left out. */
data class Step(val deed: Deed, val seed: Int)

/**
 * Somebody who uses the app without any plan. Every deed goes the way the screens go, knows
 * beforehand what must come of it, and compares: which balances change, by how much, and that
 * nothing changes at all when the app refuses.
 */
class Person(val app: AppWithoutScreens, val clock: PhoneClock) {

    val battery = PowerCut(app)

    /** What was done, for reading it after a failure. */
    val diary = mutableListOf<String>()

    var random = Random(0)
        private set
    private var count = 0

    var undoable: Undoable? = null
    var undoableImport: Undoable? = null

    /** The restores of the last seven days, the latest one last. They are undone one after the other. */
    val restores = mutableListOf<Undoable>()

    /** The backups this person has made. */
    val made = mutableListOf<MadeBackup>()

    suspend fun start() {
        app.addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        app.addCurrency(Currency("EUR", "Euro", "€", BigDecimal("0.92"))).getOrThrow()
        app.createWallet("Cash", BigDecimal("100.00"), "USD")
    }

    suspend fun take(step: Step) {
        random = Random(step.seed)
        clock.pass(1_000L + random.nextLong(60 * 60 * 1000L))
        diary += "${step.deed}: "
        val offered = undoable
        val import = undoableImport
        val restore = restores.lastOrNull()
        step.deed.run(this)
        import?.before = null
        // Another restore on top of it is taken back first, and then everything is as this one has left it
        if (step.deed != Deed.RESTORE) restore?.before = null
        offered?.before = null
        // The offer to undo something goes away soon after the next thing that is done
        if (undoable === offered && !oneIn(3)) undoable = null
    }

    fun note(text: String) {
        diary[diary.lastIndex] += text
    }

    suspend fun books() = Books.of(app)

    /** When the app last did what it does every day, by the clock of the phone. */
    var lastDailyWork: Long? = null

    // What is expected of a deed

    /**
     * Does something and compares what has changed with what should have: the balances by [changes]
     * and no others. With a [refusal] the app has to refuse for this reason, and nothing changes.
     */
    suspend fun <T : Any> expect(
        refusal: DomainError? = null,
        changes: Map<String, BigDecimal> = emptyMap(),
        work: suspend () -> Result<T?>
    ): T? {
        val before = books()
        val refusal = refusal ?: DomainError.MORE_THAN_IN_GOAL.takeIf { before.overdrawsGoal(changes) }
        val result = endingHalfWay(before, work) ?: work()
        val after = books()
        if (refusal != null) {
            note(" -> $refusal")
            val failure = result.exceptionOrNull() ?: throw AssertionError("This should have been refused: $refusal")
            if ((failure as? DomainException)?.error != refusal) throw AssertionError("Refused for another reason than $refusal", failure)
            before.requireSame(after, "Refused, and still something has changed")
            return null
        }
        val value = result.getOrElse { throw AssertionError("This should have worked", it) }
        requireChanges(before, after, changes)
        return value
    }

    /** There can't be less than nothing in a savings goal. */
    fun Books.overdrawsGoal(changes: Map<String, BigDecimal>): Boolean = goals().any { goal ->
        val change = changes[goal["id"]] ?: BigDecimal.ZERO
        change.signum() < 0 && (goal.number("balance") + change).signum() < 0
    }

    fun requireChanges(before: Books, after: Books, changes: Map<String, BigDecimal>) {
        for (wallet in before.wallets) {
            val now = after.wallet(wallet["id"]) ?: continue
            assertWithMessage("New balance of ${wallet["name"]}").that(now.number("balance"))
                .isEquivalentAccordingToCompareTo(wallet.number("balance") + (changes[wallet["id"]] ?: BigDecimal.ZERO))
        }
    }

    /**
     * Now and then the battery is empty in the middle of what the app is writing. Then nothing at all
     * has happened, the result is null, and it can be done again.
     */
    suspend fun <T : Any> endingHalfWay(before: Books, work: suspend () -> Result<T?>): Result<T?>? {
        if (!oneIn(10)) return null
        val rows = random.nextInt(1, 9)
        val result = battery.endingAt(rows, work)
        if (result == null) {
            note(" (ended at row $rows, once more)")
            before.requireSame(books(), "Ended half way through")
        }
        return result
    }

    /** The app stores no number with more than 18 digits in front of the point. */
    fun isTooLarge(vararg numbers: BigDecimal?): Boolean = numbers.any { it != null && it.abs() >= TOO_LARGE }

    /** [worth] is what the amount is in the default currency, which is noted with it. */
    fun Books.refusesAmount(
        amount: BigDecimal,
        coin: String,
        changes: Map<String, BigDecimal>,
        worth: BigDecimal? = worth(amount, coin, default!!.text("code"))
    ): DomainError? {
        val isTooLarge = isTooLarge(amount, worth) ||
            changes.any { (id, change) -> isTooLarge(change) || wallet(id)?.let { isTooLarge(it.number("balance") + change) } == true }
        return DomainError.AMOUNT_TOO_LARGE.takeIf { isTooLarge }
    }

    /**
     * One of what there is, or null. When there is none yet, it is first made with [make], so that
     * every deed has something to work with.
     */
    suspend fun <T> pickOrMake(list: suspend () -> List<T>, make: suspend () -> Unit): T? = list().pick() ?: run {
        make()
        note("; ")
        list().pick()
    }

    /** Half of the time something is taken back at once, and then all is as it was [before]. Returns whether it was. */
    suspend fun mayTakeBack(before: Books, undo: suspend () -> Result<Any>): Boolean {
        if (oneIn(2)) return false
        note(", and undo it")
        val result = endingHalfWay(books(), undo) ?: undo()
        assertWithMessage("Undone").that(result.getOrThrow()).isNotEqualTo(false)
        before.requireSame(books(), "Undoing it")
        return true
    }

    // Choosing at random

    fun oneIn(times: Int): Boolean = random.nextInt(times) == 0
    fun <T> List<T>.pick(): T? = if (isEmpty()) null else this[random.nextInt(size)]
    fun next(name: String): String = "$name ${++count}"
    fun newId(): String = "id-${clock.now}-${++count}"
    fun Books.decimals(coin: String): Int = coins.getValue(coin).text("decimals").toInt()

    /** Mostly what people spend, now and then a cent, a fortune, or a number written as older versions did: 1.5E+7. */
    fun anyAmount(decimals: Int): BigDecimal {
        val digits = if (oneIn(12)) 13 else random.nextInt(1, 6)
        val most = BigDecimal.ONE.scaleByPowerOfTen(digits + decimals).toLong()
        val units = if (oneIn(15)) 1L else random.nextLong(1, most)
        val amount = BigDecimal.valueOf(units, decimals)
        return if (oneIn(8)) amount.stripTrailingZeros() else amount
    }

    /** All of it, a part of it, or whatever comes to mind, which may be more. */
    fun partOf(whole: BigDecimal, decimals: Int): BigDecimal {
        val part = whole.multiply(BigDecimal(random.nextInt(1, 100))).movePointLeft(2).setScale(decimals, RoundingMode.DOWN)
        return when (random.nextInt(4)) {
            0 -> whole
            1, 2 -> part
            else -> anyAmount(decimals)
        }.takeIf { it.signum() > 0 } ?: anyAmount(decimals)
    }

    fun anyText(): String = TEXTS.pick()!!.let { if (oneIn(3)) next(it) else it }

    /** Mostly in the last weeks, sometimes last year or in the days to come. */
    fun anyMoment(): Long = clock.now + DAY * when (random.nextInt(10)) {
        0 -> -random.nextInt(100, 500)
        1 -> random.nextInt(1, 40)
        2, 3 -> 0
        else -> -random.nextInt(0, 60)
    } - random.nextLong(DAY)

    fun Books.everyday() = wallets.filterNot { it.isGoal }
    fun Books.goals() = wallets.filter { it.isGoal }

    /** A finished goal that got money again counts as open, because no money may be where nobody sees it. */
    fun Books.openGoals() = goals().filter { it["kind"] == "SAVINGS" || it.number("balance").signum() != 0 }

    fun Books.categoriesFor(type: TransactionType): List<String> =
        categories.filter { it["type"] == type.name && !it.isSet("isDeleted") }.map { it.text("id") }.filterNot { it in SystemCategories.ids }
}

/**
 * Something that can be undone, and how it was [before]. That is forgotten when anything else is done
 * in between. Then it may also be too late to undo it, see [refusal].
 */
class Undoable(
    val what: String,
    var before: Books?,
    val time: Long,
    val refusal: (Books) -> DomainError? = { null },
    /** What has to be true afterwards, whatever else was done in between: how it was right before, and how it is now. */
    val check: (Books, Books) -> Unit = { _, _ -> },
    /** Whether there is nothing left of it that could be undone. */
    val isGone: (Books) -> Boolean = { false },
    val undo: suspend () -> Result<Any?>
)

/** A backup as a file, and what is in it, see [withoutIds]. */
class MadeBackup(val text: String, val content: List<String>)

/** The day a moment is in, by java.time, which the app does not use. */
fun dayOf(moment: Long): LocalDate = Instant.ofEpochMilli(moment).atZone(ZoneId.systemDefault()).toLocalDate()

const val DAY = 24L * 60 * 60 * 1000

private val TOO_LARGE: BigDecimal = BigDecimal.TEN.pow(18)
private val TEXTS = listOf("", "", "Lunch", "Кофе", "قهوة, two", "\"Rent\"", "Bus 🚌", "a\nb")
